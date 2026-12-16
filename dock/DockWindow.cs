using System;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Effects;
using System.Windows.Media.Imaging;
using System.Windows.Threading;

namespace CapsulaDock
{
    /// <summary>
    /// O dock: um mini player flutuante que controla a música e os apps do celular.
    /// A aparência vem de um dos cinco layouts (Views); aqui ficam a conexão, o estado e o menu.
    /// </summary>
    public class DockWindow : Window, IDock
    {
        static readonly Color BaseColor = Color.FromArgb(0xF2, 0x1C, 0x1B, 0x21);

        readonly Config cfg = Config.Load();
        readonly SolidColorBrush cardBrush = new SolidColorBrush(BaseColor);
        readonly Grid host = new Grid();
        readonly ContentControl viewHost = new ContentControl();
        DockView view;
        ContextMenu menu;
        MenuItem updateItem, checkItem;

        // pareamento
        readonly Border pairCard;
        readonly TextBlock pairStatus;
        readonly TextBox hostBox, codeBox;

        // fila
        readonly Popup queuePopup;
        readonly StackPanel queueList = new StackPanel { Margin = new Thickness(6) };
        long queueShownFor = -1;

        MediaState state;
        long artVersion = -1;
        ImageBrush artBrush;
        Color? albumTint;
        string lastTitle;
        bool closing, checking;
        DateTime wheelAt = DateTime.MinValue;
        CancellationTokenSource cts = new CancellationTokenSource();
        System.Windows.Forms.NotifyIcon tray;
        UpdateInfo update;
        readonly DispatcherTimer saveTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(600) };

        public Config Cfg => cfg;
        public Brush CardBrush => cardBrush;
        public bool PopupBusy => queuePopup.IsOpen || (menu != null && menu.IsOpen) || (view != null && view.Popups.Any(p => p.IsOpen && !p.StaysOpen));

        public DockWindow(bool justUpdated = false)
        {
            Title = "Capsula Dock";
            WindowStyle = WindowStyle.None;
            AllowsTransparency = true;
            Background = Brushes.Transparent;
            ResizeMode = ResizeMode.NoResize;
            ShowInTaskbar = false;
            SizeToContent = SizeToContent.WidthAndHeight;
            Topmost = cfg.Topmost;
            Opacity = cfg.Opacity;
            FontFamily = Ui.Font;

            // ---------- pareamento ----------
            var pair = new StackPanel { Width = 300 };
            var head = new DockPanel();
            var close = Ui.Icon(Ui.GClose, 26, false, () => { if (cfg.Paired) ShowPlayer(); }, "Fechar");
            DockPanel.SetDock(close, Dock.Right);
            head.Children.Add(close);
            head.Children.Add(Ui.Text("Conectar ao celular", 15, Ui.White, true));
            pair.Children.Add(head);
            pairStatus = Ui.Text("", 12, Ui.Soft);
            pairStatus.TextWrapping = TextWrapping.Wrap;
            pairStatus.TextTrimming = TextTrimming.None;
            pairStatus.Margin = new Thickness(0, 6, 0, 10);
            pair.Children.Add(pairStatus);
            pair.Children.Add(FieldLabel("Endereço do celular"));
            hostBox = MakeInput();
            pair.Children.Add(hostBox);
            pair.Children.Add(FieldLabel("Código (na Cápsula: Controle pelo PC)"));
            codeBox = MakeInput();
            codeBox.FontSize = 18;
            codeBox.MaxLength = 7;
            codeBox.KeyDown += (s, e) => { if (e.Key == Key.Enter) Connect(); };
            pair.Children.Add(codeBox);
            var buttons = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 12, 0, 0), HorizontalAlignment = HorizontalAlignment.Right };
            buttons.Children.Add(TextButton("Procurar de novo", false, () => Discover()));
            buttons.Children.Add(TextButton("Conectar", true, () => Connect()));
            pair.Children.Add(buttons);
            pairCard = new Border
            {
                CornerRadius = new CornerRadius(18), Background = cardBrush, BorderBrush = Ui.Line, BorderThickness = new Thickness(1),
                Padding = new Thickness(16), Margin = new Thickness(14), Child = pair, Visibility = Visibility.Collapsed,
                Effect = new DropShadowEffect { BlurRadius = 22, ShadowDepth = 3, Opacity = 0.45, Color = Colors.Black },
            };

            host.Children.Add(viewHost);
            host.Children.Add(pairCard);
            Content = host;

            // ---------- fila ----------
            queuePopup = new Popup
            {
                AllowsTransparency = true, StaysOpen = false, PopupAnimation = PopupAnimation.Fade,
                Child = new Border
                {
                    Background = new SolidColorBrush(Color.FromArgb(0xF5, 0x1C, 0x1B, 0x21)), BorderBrush = Ui.Line,
                    BorderThickness = new Thickness(1), CornerRadius = new CornerRadius(14), Width = 320, Margin = new Thickness(0, 6, 0, 6),
                    Child = new ScrollViewer { MaxHeight = 360, VerticalScrollBarVisibility = ScrollBarVisibility.Auto, Content = queueList },
                },
            };

            // ---------- janela ----------
            menu = BuildMenu();
            MouseLeftButtonDown += (s, e) =>
            {
                // arrastar solta a posição fixa
                if (cfg.Anchor != "FREE") { cfg.Anchor = "FREE"; cfg.Save(); RefreshMenu(); }
                try { DragMove(); } catch { }
                NotifySide();
            };
            MouseWheel += (s, e) => Cmd(e.Delta > 0 ? "volup" : "voldown");
            MouseEnter += (s, e) => view?.Hover?.Invoke(true);
            MouseLeave += (s, e) => view?.Hover?.Invoke(false);
            Deactivated += (s, e) => view?.Deactivated?.Invoke();
            LocationChanged += (s, e) => { saveTimer.Stop(); saveTimer.Start(); };
            SizeChanged += (s, e) => ApplyAnchor();
            saveTimer.Tick += (s, e) =>
            {
                saveTimer.Stop();
                cfg.Left = Left;
                cfg.Top = Top;
                cfg.Save();
            };
            Loaded += (s, e) =>
            {
                PlaceOnScreen();
                NotifySide();
                // ao iniciar com o Windows a barra de tarefas e a escala dos monitores ainda podem mudar:
                // confere de novo a posição e o tamanho logo depois
                var settle = new DispatcherTimer { Interval = TimeSpan.FromSeconds(4) };
                int rounds = 0;
                settle.Tick += (s2, e2) =>
                {
                    if (++rounds >= 3) settle.Stop();
                    InvalidateMeasure();
                    UpdateLayout();
                    ApplyAnchor();
                };
                settle.Start();
            };
            DpiChanged += (s, e) => Dispatcher.BeginInvoke(new Action(() => { UpdateLayout(); ApplyAnchor(); }), DispatcherPriority.Loaded);
            SourceInitialized += (s, e) =>
            {
                HwndSource.FromHwnd(new WindowInteropHelper(this).Handle)?.AddHook(WndProc);
                SetHotkeys(cfg.Hotkeys);
                if (cfg.MediaKeys) SetMediaKeys(true);
            };
            Microsoft.Win32.SystemEvents.DisplaySettingsChanged += (s, e) => Dispatcher.BeginInvoke(new Action(ApplyAnchor));
            Closing += (s, e) => { if (!closing) { e.Cancel = true; Hide(); } };

            var tick = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(250) };
            tick.Tick += (s, e) => RenderProgress();
            tick.Start();

            SetupTray();
            BuildView();
            if (cfg.Paired) ShowPlayer(); else ShowPair();
            Loop();
            CheckUpdates();
            if (justUpdated)
                tray?.ShowBalloonTip(4000, "Capsula Dock atualizado", "Agora na versão " + Updater.CurrentText + ".", System.Windows.Forms.ToolTipIcon.Info);
        }

        // ---------- layout ----------

        /// <summary>Monta (de novo) o layout escolhido e reaplica o estado atual.</summary>
        void BuildView()
        {
            if (view != null) foreach (var p in view.Popups) p.IsOpen = false;
            queuePopup.IsOpen = false;
            view = Views.Build(cfg.Layout, this);
            view.Root.LayoutTransform = Math.Abs(cfg.Scale - 1) < 0.01 ? Transform.Identity : new ScaleTransform(cfg.Scale, cfg.Scale);
            view.Root.ContextMenu = menu;
            viewHost.Content = view.Root;
            foreach (var a in view.Arts) SetArt(a);
            NotifySide();
            Render();
            if (state == null) ShowStatus(cfg.Paired ? "Conectando…" : "Capsula", cfg.Paired ? "Procurando o celular" : "Conecte ao celular");
            Dispatcher.BeginInvoke(new Action(ApplyAnchor), DispatcherPriority.Loaded);
        }

        void SetLayout(string l)
        {
            cfg.Layout = l;
            // a faixa lateral nasce grudada na borda direita
            if (l == "E" && cfg.Anchor == "FREE") cfg.Anchor = "MR";
            if (l != "E" && (cfg.Anchor == "MR" || cfg.Anchor == "ML")) cfg.Anchor = "BR";
            // a ilha nasce no alto, no meio
            if (l == "B" && cfg.Anchor == "FREE" && double.IsNaN(cfg.Left)) cfg.Anchor = "TC";
            cfg.Save();
            RefreshMenu();
            BuildView();
        }

        /// <summary>Avisa o layout se o dock está na metade de baixo da tela (a gaveta abre para cima).</summary>
        void NotifySide()
        {
            if (view?.PlacedInBottomHalf == null) return;
            bool bottom;
            if (cfg.Anchor.Length == 2 && cfg.Anchor != "MR" && cfg.Anchor != "ML") bottom = cfg.Anchor[0] == 'B';
            else bottom = !IsLoaded || Top + ActualHeight / 2 > SystemParameters.WorkArea.Top + SystemParameters.WorkArea.Height / 2;
            view.PlacedInBottomHalf(bottom);
        }

        // ---------- montagem do pareamento e do menu ----------

        static TextBlock FieldLabel(string t)
        {
            var l = Ui.Text(t, 11, Ui.Soft);
            l.Margin = new Thickness(2, 6, 0, 3);
            return l;
        }

        static TextBox MakeInput() => new TextBox
        {
            Background = new SolidColorBrush(Color.FromArgb(0x22, 0xFF, 0xFF, 0xFF)),
            Foreground = Ui.White, CaretBrush = Ui.White, BorderThickness = new Thickness(0),
            Padding = new Thickness(8, 6, 8, 6), FontSize = 13,
        };

        static Border TextButton(string text, bool primary, Action onClick)
        {
            var normal = primary ? Ui.White : Ui.Faint;
            var b = new Border
            {
                CornerRadius = new CornerRadius(14), Padding = new Thickness(14, 6, 14, 6), Margin = new Thickness(8, 0, 0, 0),
                Background = normal, Cursor = Cursors.Hand,
                Child = new TextBlock { Text = text, Foreground = primary ? Brushes.Black : Ui.White, FontSize = 12, FontWeight = FontWeights.SemiBold },
            };
            b.MouseEnter += (s, e) => b.Opacity = 0.85;
            b.MouseLeave += (s, e) => b.Opacity = 1;
            b.MouseLeftButtonDown += (s, e) => e.Handled = true;
            b.MouseLeftButtonUp += (s, e) => { e.Handled = true; onClick(); };
            return b;
        }

        static readonly string[][] Anchors =
        {
            new[] { "FREE", "Livre (arrastar)" },
            new[] { "TL", "Em cima, à esquerda" },
            new[] { "TC", "Em cima, no meio" },
            new[] { "TR", "Em cima, à direita" },
            new[] { "BL", "Embaixo, à esquerda" },
            new[] { "BC", "Embaixo, no meio" },
            new[] { "BR", "Embaixo, à direita" },
            new[] { "ML", "Grudado na borda esquerda" },
            new[] { "MR", "Grudado na borda direita" },
        };
        static readonly double[][] Scales = { new[] { 0.9 }, new[] { 1.0 }, new[] { 1.15 }, new[] { 1.3 } };
        static readonly string[] ScaleNames = { "Pequeno", "Normal", "Grande", "Maior" };
        static readonly double[] Opacities = { 1.0, 0.9, 0.8, 0.7 };

        MenuItem layoutMenu, anchorMenu, scaleMenu, opacityMenu;

        MenuItem Check(string header, bool value, Action<bool> onChange)
        {
            var m = new MenuItem { Header = header, IsCheckable = true, IsChecked = value };
            m.Click += (s, e) => { onChange(m.IsChecked); cfg.Save(); };
            return m;
        }

        MenuItem Radio(MenuItem parent, string header, object tag, Action onPick)
        {
            var i = new MenuItem { Header = header, IsCheckable = true, Tag = tag };
            i.Click += (s, e) => { onPick(); RefreshMenu(); };
            parent.Items.Add(i);
            return i;
        }

        ContextMenu BuildMenu()
        {
            var m = new ContextMenu();

            // Aparência: layout, tamanho, transparência e cores
            var look = new MenuItem { Header = "Aparência" };
            layoutMenu = new MenuItem { Header = "Layout" };
            foreach (var l in Views.All)
            {
                var key = l[0];
                Radio(layoutMenu, l[0] + " · " + l[1], key, () => SetLayout(key));
            }
            look.Items.Add(layoutMenu);
            scaleMenu = new MenuItem { Header = "Tamanho" };
            for (int i = 0; i < Scales.Length; i++)
            {
                var sc = Scales[i][0];
                Radio(scaleMenu, ScaleNames[i], sc, () => { cfg.Scale = sc; cfg.Save(); BuildView(); });
            }
            look.Items.Add(scaleMenu);
            opacityMenu = new MenuItem { Header = "Transparência" };
            foreach (var o in Opacities)
            {
                var op = o;
                Radio(opacityMenu, op >= 0.999 ? "Sem transparência" : Math.Round(op * 100) + "% visível", op, () => { cfg.Opacity = op; Opacity = op; cfg.Save(); });
            }
            look.Items.Add(opacityMenu);
            look.Items.Add(new Separator());
            look.Items.Add(Check("Fundo com a cor do álbum", cfg.AlbumColor, v => { cfg.AlbumColor = v; ApplyAlbumColor(); }));
            look.Items.Add(Check("Barra única compacta (sem nome da música)", cfg.Compact, v => { cfg.Compact = v; cfg.Save(); BuildView(); }));
            m.Items.Add(look);

            anchorMenu = new MenuItem { Header = "Posição na tela" };
            foreach (var a in Anchors)
            {
                var key = a[0];
                Radio(anchorMenu, a[1], key, () =>
                {
                    var edge = key == "ML" || key == "MR";
                    var wasEdge = cfg.Anchor == "ML" || cfg.Anchor == "MR";
                    cfg.Anchor = key;
                    cfg.Save();
                    // a faixa lateral muda de forma quando gruda numa borda
                    if (cfg.Layout == "E" && (edge || wasEdge)) BuildView(); else { ApplyAnchor(); NotifySide(); }
                });
            }
            m.Items.Add(anchorMenu);
            m.Items.Add(Check("Sempre por cima", cfg.Topmost, v => { cfg.Topmost = v; Topmost = v; }));
            m.Items.Add(new Separator());
            m.Items.Add(Check("Avisar ao trocar de música", cfg.Notify, v => cfg.Notify = v));
            m.Items.Add(Check("Atalhos: Ctrl+Alt + Espaço, ← →, ↑ ↓, PgUp/PgDn", cfg.Hotkeys, v => { cfg.Hotkeys = v; SetHotkeys(v); }));
            m.Items.Add(Check("Teclas de mídia do teclado controlam o celular", cfg.MediaKeys, v =>
            {
                cfg.MediaKeys = v;
                if (!SetMediaKeys(v) && v)
                    MessageBox.Show(this, "Outro programa já usa as teclas de mídia, então nem todas puderam ser usadas pelo dock.",
                        "Capsula Dock", MessageBoxButton.OK, MessageBoxImage.Information);
            }));
            var auto = new MenuItem { Header = "Iniciar com o Windows", IsCheckable = true, IsChecked = Config.AutoStart };
            auto.Click += (s, e) => Config.AutoStart = auto.IsChecked;
            m.Items.Add(auto);
            m.Items.Add(new Separator());
            updateItem = new MenuItem { Header = "Atualizar o dock", Visibility = Visibility.Collapsed, FontWeight = FontWeights.SemiBold };
            updateItem.Click += (s, e) => ApplyUpdate();
            m.Items.Add(updateItem);
            var upd = new MenuItem { Header = "Atualizações" };
            upd.Items.Add(new MenuItem { Header = "Versão instalada: " + Updater.CurrentText, IsEnabled = false });
            checkItem = new MenuItem { Header = "Verificar agora" };
            checkItem.Click += (s, e) => CheckNow();
            upd.Items.Add(checkItem);
            upd.Items.Add(Check("Verificar sozinho (a cada 6 horas)", cfg.AutoCheck, v => cfg.AutoCheck = v));
            m.Items.Add(upd);
            var repair = new MenuItem { Header = "Conectar a outro celular…" };
            repair.Click += (s, e) => ShowPair();
            m.Items.Add(repair);
            var hide = new MenuItem { Header = "Esconder (fica na bandeja)" };
            hide.Click += (s, e) => Hide();
            m.Items.Add(hide);
            var exit = new MenuItem { Header = "Sair" };
            exit.Click += (s, e) => Quit();
            m.Items.Add(exit);
            RefreshMenu();
            return m;
        }

        void RefreshMenu()
        {
            Mark(layoutMenu, i => (string)i.Tag == cfg.Layout);
            Mark(anchorMenu, i => (string)i.Tag == cfg.Anchor);
            Mark(scaleMenu, i => Math.Abs((double)i.Tag - cfg.Scale) < 0.01);
            Mark(opacityMenu, i => Math.Abs((double)i.Tag - cfg.Opacity) < 0.01);
        }

        static void Mark(MenuItem parent, Func<MenuItem, bool> on)
        {
            if (parent == null) return;
            foreach (var o in parent.Items)
                if (o is MenuItem i) i.IsChecked = on(i);
        }

        void SetupTray()
        {
            tray = new System.Windows.Forms.NotifyIcon { Text = "Capsula Dock", Visible = true };
            try { tray.Icon = System.Drawing.Icon.ExtractAssociatedIcon(System.Reflection.Assembly.GetExecutingAssembly().Location); }
            catch { tray.Icon = System.Drawing.SystemIcons.Application; }
            var tm = new System.Windows.Forms.ContextMenuStrip();
            tm.Items.Add("Mostrar / esconder", null, (s, e) => ToggleVisible());
            var layouts = new System.Windows.Forms.ToolStripMenuItem("Layout");
            foreach (var l in Views.All)
            {
                var key = l[0];
                layouts.DropDownItems.Add(l[0] + " · " + l[1], null, (s, e) => { Show(); SetLayout(key); });
            }
            tm.Items.Add(layouts);
            tm.Items.Add("Conectar a outro celular…", null, (s, e) => { Show(); ShowPair(); });
            tm.Items.Add("Sair", null, (s, e) => Quit());
            tray.ContextMenuStrip = tm;
            tray.MouseClick += (s, e) => { if (e.Button == System.Windows.Forms.MouseButtons.Left) ToggleVisible(); };
            tray.BalloonTipClicked += (s, e) => { if (update != null) ApplyUpdate(); else { Show(); Activate(); } };
        }

        void ToggleVisible()
        {
            if (IsVisible) Hide();
            else { Show(); Activate(); ApplyAnchor(); }
        }

        void Quit()
        {
            closing = true;
            cts.Cancel();
            SetHotkeys(false);
            SetMediaKeys(false);
            cfg.Left = Left;
            cfg.Top = Top;
            cfg.Save();
            if (tray != null) { tray.Visible = false; tray.Dispose(); }
            Application.Current.Shutdown();
        }

        // ---------- posição ----------

        void PlaceOnScreen()
        {
            if (cfg.Anchor != "FREE") { ApplyAnchor(); return; }
            var wa = SystemParameters.WorkArea;
            if (double.IsNaN(cfg.Left) || double.IsNaN(cfg.Top) ||
                cfg.Left < SystemParameters.VirtualScreenLeft - 50 || cfg.Top < SystemParameters.VirtualScreenTop - 50 ||
                cfg.Left > SystemParameters.VirtualScreenLeft + SystemParameters.VirtualScreenWidth - 80 ||
                cfg.Top > SystemParameters.VirtualScreenTop + SystemParameters.VirtualScreenHeight - 60)
            {
                Left = wa.Right - ActualWidth - 8;
                Top = wa.Bottom - ActualHeight - 8;
            }
            else
            {
                Left = cfg.Left;
                Top = cfg.Top;
            }
        }

        /// <summary>Encosta o dock no canto, no meio ou numa borda da tela em que ele está.</summary>
        void ApplyAnchor()
        {
            if (cfg.Anchor == "FREE" || cfg.Anchor.Length != 2 || !IsLoaded) return;
            var hwnd = new WindowInteropHelper(this).Handle;
            var wa = System.Windows.Forms.Screen.FromHandle(hwnd).WorkingArea; // em pixels
            var src = PresentationSource.FromVisual(this);
            var m = src?.CompositionTarget?.TransformFromDevice ?? Matrix.Identity;
            var tl = m.Transform(new Point(wa.Left, wa.Top));
            var br = m.Transform(new Point(wa.Right, wa.Bottom));
            double w = ActualWidth, h = ActualHeight;
            var v = cfg.Anchor[0];
            var hz = cfg.Anchor[1];
            if (v == 'M')
            {
                Left = hz == 'L' ? tl.X : br.X - w;
                Top = (tl.Y + br.Y - h) / 2;
                return;
            }
            Left = hz == 'L' ? tl.X : hz == 'C' ? (tl.X + br.X - w) / 2 : br.X - w;
            Top = v == 'T' ? tl.Y : br.Y - h;
        }

        void ShowPlayer()
        {
            pairCard.Visibility = Visibility.Collapsed;
            viewHost.Visibility = Visibility.Visible;
            Render();
        }

        void ShowPair(string message = null)
        {
            viewHost.Visibility = Visibility.Collapsed;
            pairCard.Visibility = Visibility.Visible;
            hostBox.Text = cfg.Host;
            codeBox.Text = "";
            pairStatus.Text = message ?? "Na Cápsula, abra Controle pelo PC e ligue a opção. O celular e o PC precisam estar no mesmo Wi-Fi.";
            if (string.IsNullOrEmpty(cfg.Host)) Discover();
            codeBox.Focus();
        }

        // ---------- fila ----------

        public async void ToggleQueue(FrameworkElement anchor)
        {
            if (queuePopup.IsOpen) { queuePopup.IsOpen = false; return; }
            queuePopup.PlacementTarget = anchor ?? view?.Anchor;
            var bottomHalf = Top + ActualHeight / 2 > SystemParameters.WorkArea.Top + SystemParameters.WorkArea.Height / 2;
            queuePopup.Placement = bottomHalf ? PlacementMode.Top : PlacementMode.Bottom;
            queueList.Children.Clear();
            queueList.Children.Add(Ui.Text("Carregando a fila…", 12, Ui.Soft));
            queuePopup.IsOpen = true;
            await FillQueue();
        }

        async Task FillQueue()
        {
            queueShownFor = state?.Qv ?? -1;
            var items = await Link.Queue(cfg);
            queueList.Children.Clear();
            var head = Ui.Text("A seguir", 11, Ui.Soft, true);
            head.Margin = new Thickness(10, 6, 10, 4);
            queueList.Children.Add(head);
            if (items.Count == 0)
            {
                var none = Ui.Text("Este app não mostra a fila.", 12, Ui.Soft);
                none.Margin = new Thickness(10, 4, 10, 8);
                queueList.Children.Add(none);
                return;
            }
            foreach (var it in items)
            {
                var id = it.Id;
                var sp = new StackPanel();
                sp.Children.Add(Ui.Text(it.Title, 13, Ui.White));
                if (!string.IsNullOrEmpty(it.Artist)) sp.Children.Add(Ui.Text(it.Artist, 11, Ui.Soft));
                var row = new Border
                {
                    CornerRadius = new CornerRadius(10), Padding = new Thickness(10, 6, 10, 6), Cursor = Cursors.Hand,
                    Background = Brushes.Transparent, Child = sp, ToolTip = "Tocar agora",
                };
                row.MouseEnter += (s, e) => row.Background = Ui.Hover;
                row.MouseLeave += (s, e) => row.Background = Brushes.Transparent;
                row.MouseLeftButtonUp += (s, e) => { Cmd("queue", id); queuePopup.IsOpen = false; };
                queueList.Children.Add(row);
            }
        }

        // ---------- atalhos de teclado (funcionam com qualquer programa aberto) ----------

        [DllImport("user32.dll")] static extern bool RegisterHotKey(IntPtr hWnd, int id, uint mods, uint vk);
        [DllImport("user32.dll")] static extern bool UnregisterHotKey(IntPtr hWnd, int id);
        const uint ModAlt = 0x1, ModCtrl = 0x2, ModNoRepeat = 0x4000;
        static readonly int[] HotIds = { 1, 2, 3, 4, 5, 6, 7 };
        // espaço, →, ←, ↑, ↓, Page Down, Page Up
        static readonly uint[] HotVks = { 0x20, 0x27, 0x25, 0x26, 0x28, 0x22, 0x21 };
        static readonly string[] HotCmds = { "toggle", "next", "prev", "volup", "voldown", "scrollNext", "scrollPrev" };
        // teclas de mídia do teclado (sem modificador): play/pause, próxima, anterior
        static readonly int[] MediaIds = { 21, 22, 23 };
        static readonly uint[] MediaVks = { 0xB3, 0xB0, 0xB1 };
        static readonly string[] MediaCmds = { "toggle", "next", "prev" };

        bool SetMediaKeys(bool on)
        {
            var h = new WindowInteropHelper(this).Handle;
            if (h == IntPtr.Zero) return true;
            var ok = true;
            for (int i = 0; i < MediaIds.Length; i++)
            {
                UnregisterHotKey(h, MediaIds[i]);
                if (on && !RegisterHotKey(h, MediaIds[i], ModNoRepeat, MediaVks[i])) ok = false;
            }
            return ok;
        }

        void SetHotkeys(bool on)
        {
            var h = new WindowInteropHelper(this).Handle;
            if (h == IntPtr.Zero) return;
            for (int i = 0; i < HotIds.Length; i++)
            {
                UnregisterHotKey(h, HotIds[i]);
                if (on) RegisterHotKey(h, HotIds[i], ModCtrl | ModAlt | (HotCmds[i].StartsWith("vol") || HotCmds[i].StartsWith("scroll") ? 0u : ModNoRepeat), HotVks[i]);
            }
        }

        IntPtr WndProc(IntPtr hwnd, int msg, IntPtr wParam, IntPtr lParam, ref bool handled)
        {
            if (msg != 0x0312) return IntPtr.Zero; // WM_HOTKEY
            var id = wParam.ToInt32();
            var i = Array.IndexOf(HotIds, id);
            var cmd = i >= 0 ? HotCmds[i] : null;
            var j = Array.IndexOf(MediaIds, id);
            if (j >= 0) cmd = MediaCmds[j];
            if (cmd != null)
            {
                if (cmd == "toggle") TogglePlay(); else Cmd(cmd);
                handled = true;
            }
            return IntPtr.Zero;
        }

        // ---------- atualização ----------

        async void CheckUpdates()
        {
            await Task.Delay(TimeSpan.FromSeconds(20)); // deixa a conexão com o celular ir primeiro
            while (!closing)
            {
                if (cfg.AutoCheck)
                {
                    var r = await Updater.CheckDetailed();
                    if (r.Status == UpdateStatus.Newer) Offer(r.Info, false);
                }
                await Task.Delay(TimeSpan.FromHours(6));
            }
        }

        async void CheckNow()
        {
            if (checking) return;
            checking = true;
            checkItem.Header = "Verificando…";
            var r = await Updater.CheckDetailed();
            checking = false;
            checkItem.Header = "Verificar agora";
            switch (r.Status)
            {
                case UpdateStatus.Newer:
                    Offer(r.Info, true);
                    break;
                case UpdateStatus.UpToDate:
                    MessageBox.Show(this, "Você já tem a versão mais recente (" + Updater.CurrentText + ").", "Capsula Dock",
                        MessageBoxButton.OK, MessageBoxImage.Information);
                    break;
                default:
                    MessageBox.Show(this, "Não consegui verificar agora. Confira a internet e tente de novo.", "Capsula Dock",
                        MessageBoxButton.OK, MessageBoxImage.Warning);
                    break;
            }
        }

        void Offer(UpdateInfo u, bool ask)
        {
            var isNew = update == null || u.Version > update.Version;
            update = u;
            updateItem.Header = "Atualizar para a versão " + u.Version;
            updateItem.Visibility = Visibility.Visible;
            if (ask)
            {
                var ok = MessageBox.Show(this,
                    "Há uma versão nova do Capsula Dock: " + u.Version + " (você tem a " + Updater.CurrentText + ").\n\nAtualizar agora? O dock fecha e abre de novo sozinho.",
                    "Capsula Dock", MessageBoxButton.YesNo, MessageBoxImage.Question);
                if (ok == MessageBoxResult.Yes) ApplyUpdate();
            }
            else if (isNew)
            {
                tray?.ShowBalloonTip(6000, "Nova versão do Capsula Dock (" + u.Version + ")", "Clique aqui para atualizar.", System.Windows.Forms.ToolTipIcon.Info);
            }
        }

        async void ApplyUpdate()
        {
            if (update == null) return;
            updateItem.Header = "Baixando a atualização…";
            updateItem.IsEnabled = false;
            if (await Updater.Apply(update)) { Quit(); return; }
            updateItem.IsEnabled = true;
            updateItem.Header = "Não deu para atualizar — tentar de novo";
            MessageBox.Show(this, "Não consegui baixar a atualização. Confira a internet e tente de novo.", "Capsula Dock",
                MessageBoxButton.OK, MessageBoxImage.Warning);
        }

        // ---------- pareamento ----------

        async void Discover()
        {
            pairStatus.Text = "Procurando a Cápsula na rede…";
            var phones = await Link.Discover();
            if (phones.Count == 0)
            {
                pairStatus.Text = "Não encontrei sozinho. Digite o endereço que aparece na Cápsula (Controle pelo PC) e o código.";
                return;
            }
            var p = phones.FirstOrDefault(x => x.Name == cfg.Device) ?? phones[0];
            hostBox.Text = p.Host;
            cfg.Port = p.Port;
            pairStatus.Text = phones.Count == 1
                ? "Encontrei: " + p.Name + ". Digite o código que aparece na Cápsula."
                : "Encontrei " + phones.Count + " celulares; usando " + p.Name + ". Digite o código.";
            codeBox.Focus();
        }

        async void Connect()
        {
            var hostText = hostBox.Text.Trim();
            var code = new string(codeBox.Text.Where(char.IsDigit).ToArray());
            if (hostText.Length == 0 || code.Length == 0)
            {
                pairStatus.Text = "Preencha o endereço e o código.";
                return;
            }
            var test = new Config { Host = hostText, Port = cfg.Port, Code = code };
            pairStatus.Text = "Conectando…";
            var name = await Link.Hello(test);
            if (name == null)
            {
                pairStatus.Text = "Não deu certo. Confira o código e se a opção está ligada na Cápsula, com os dois no mesmo Wi-Fi.";
                return;
            }
            cfg.Host = hostText;
            cfg.Code = code;
            cfg.Device = name;
            cfg.Save();
            ShowPlayer();
            cts.Cancel(); // recomeça a escuta já com os novos dados
        }

        // ---------- comandos (usados pelos layouts) ----------

        public void Cmd(string c, long? v = null)
        {
            if (cfg.Paired) Link.Command(cfg, c, v);
        }

        public void TogglePlay()
        {
            Cmd("toggle");
            if (state == null) return;
            // resposta imediata; o celular confirma em seguida
            state.Pos = state.PosNow;
            state.ReceivedAt = DateTime.UtcNow;
            state.Playing = !state.Playing;
            Render();
        }

        public void Seek(double frac)
        {
            if (state == null || state.Dur <= 0) return;
            var ms = (long)(frac * state.Dur);
            state.Pos = ms;
            state.ReceivedAt = DateTime.UtcNow;
            Cmd("seek", ms);
            RenderProgress();
        }

        public void SetVolume(double frac)
        {
            if (state == null || state.Vol < 0) return;
            Cmd("vol", (long)Math.Round(frac * state.VolMax));
        }

        public void SetBright(double frac) => Cmd("bright", (long)Math.Max(1, Math.Round(frac * 255)));

        public void SetTorchLevel(double frac)
        {
            if (state != null) Cmd("torchLevel", (long)Math.Max(1, Math.Round(frac * state.TorchMax)));
        }

        public void SetNoise(int mode)
        {
            Cmd("noise", mode);
            if (state != null) { state.Noise = mode; RenderControls(); }
        }

        public void CycleNoise()
        {
            var cur = state?.Noise ?? 0;
            var i = Array.IndexOf(Views.NoiseModes, cur);
            SetNoise(Views.NoiseModes[(i + 1 + Views.NoiseModes.Length) % Views.NoiseModes.Length]);
        }

        public void ScrollWheelOn(UIElement e)
        {
            e.MouseWheel += (s, a) =>
            {
                a.Handled = true;
                if (state == null || !state.CanScroll || (DateTime.UtcNow - wheelAt).TotalMilliseconds < 450) return;
                wheelAt = DateTime.UtcNow;
                Cmd(a.Delta < 0 ? "scrollNext" : "scrollPrev");
            };
        }

        // ---------- conexão ----------

        async void Loop()
        {
            long version = -1;
            int fails = 0;
            while (!closing)
            {
                if (!cfg.Paired || pairCard.Visibility == Visibility.Visible)
                {
                    await Task.Delay(500);
                    version = -1;
                    continue;
                }
                if (cts.IsCancellationRequested) cts = new CancellationTokenSource();
                try
                {
                    var st = await Link.State(cfg, version, cts.Token);
                    fails = 0;
                    version = st.Version;
                    state = st;
                    if (st.Art != artVersion) LoadArt(st.Art);
                    Render();
                }
                catch (UnauthorizedAccessException)
                {
                    ShowPair("O código mudou na Cápsula. Digite o novo código.");
                }
                catch (OperationCanceledException) when (cts.IsCancellationRequested && !closing)
                {
                    version = -1;
                }
                catch (Exception)
                {
                    if (closing) break;
                    version = -1;
                    fails++;
                    state = null;
                    ShowStatus("Sem conexão com o celular", "Confira o Wi-Fi e a Cápsula. Tentando de novo…");
                    if (fails % 3 == 0)
                    {
                        // o endereço do celular pode ter mudado: procura de novo pelo nome
                        var phones = await Link.Discover(1500);
                        var p = phones.FirstOrDefault(x => x.Name == cfg.Device) ?? (phones.Count == 1 ? phones[0] : null);
                        if (p != null && p.Host != cfg.Host)
                        {
                            cfg.Host = p.Host;
                            cfg.Port = p.Port;
                            cfg.Save();
                        }
                    }
                    await Task.Delay(Math.Min(3000 * fails, 15000));
                }
            }
        }

        // ---------- capa e cor ----------

        async void LoadArt(long v)
        {
            artVersion = v;
            if (v == 0)
            {
                artBrush = null;
                albumTint = null;
                foreach (var a in view.Arts) SetArt(a);
                ApplyAlbumColor();
                return;
            }
            var bytes = await Link.Art(cfg);
            if (bytes == null || artVersion != v) return;
            try
            {
                var img = new BitmapImage();
                using (var ms = new MemoryStream(bytes))
                {
                    img.BeginInit();
                    img.CacheOption = BitmapCacheOption.OnLoad;
                    img.StreamSource = ms;
                    img.EndInit();
                }
                img.Freeze();
                artBrush = new ImageBrush(img) { Stretch = Stretch.UniformToFill };
                artBrush.Freeze();
                albumTint = MainColor(img);
                foreach (var a in view.Arts) SetArt(a);
                ApplyAlbumColor();
            }
            catch { }
        }

        void SetArt(Border a)
        {
            if (artBrush != null)
            {
                a.Background = artBrush;
                a.Child = null;
            }
            else
            {
                a.Background = Ui.Faint;
                a.Child = Ui.Placeholder(Math.Min(a.Width, a.Height));
            }
        }

        /// <summary>Cor marcante da capa: média das cores, com mais peso para as vivas.</summary>
        static Color? MainColor(BitmapSource img)
        {
            try
            {
                var small = new TransformedBitmap(img, new ScaleTransform(16.0 / img.PixelWidth, 16.0 / img.PixelHeight));
                var conv = new FormatConvertedBitmap(small, PixelFormats.Bgra32, null, 0);
                int w = conv.PixelWidth, h = conv.PixelHeight;
                var px = new byte[w * h * 4];
                conv.CopyPixels(px, w * 4, 0);
                double r = 0, g = 0, b = 0, total = 0;
                for (int i = 0; i < px.Length; i += 4)
                {
                    double bb = px[i], gg = px[i + 1], rr = px[i + 2];
                    var max = Math.Max(rr, Math.Max(gg, bb));
                    var min = Math.Min(rr, Math.Min(gg, bb));
                    var sat = max <= 0 ? 0 : (max - min) / max;
                    var weight = 0.15 + sat * sat * (max / 255.0);
                    r += rr * weight; g += gg * weight; b += bb * weight; total += weight;
                }
                if (total <= 0) return null;
                return Color.FromRgb((byte)(r / total), (byte)(g / total), (byte)(b / total));
            }
            catch { return null; }
        }

        /// <summary>Fundo escuro levemente tingido com a cor da capa, numa transição suave.</summary>
        void ApplyAlbumColor()
        {
            var target = BaseColor;
            if (cfg.AlbumColor && albumTint.HasValue)
            {
                var c = albumTint.Value;
                const double k = 0.38;
                target = Color.FromArgb(0xF2,
                    (byte)(BaseColor.R + (c.R - BaseColor.R) * k),
                    (byte)(BaseColor.G + (c.G - BaseColor.G) * k),
                    (byte)(BaseColor.B + (c.B - BaseColor.B) * k));
            }
            cardBrush.BeginAnimation(SolidColorBrush.ColorProperty, new ColorAnimation(target, TimeSpan.FromMilliseconds(700)));
        }

        // ---------- desenhar o estado ----------

        void ShowStatus(string title, string subtitle)
        {
            if (view == null) return;
            foreach (var t in view.Titles) t.Text = title;
            foreach (var t in view.Subtitles) t.Text = subtitle;
            foreach (var t in view.Combined) t.Text = title;
        }

        void Render()
        {
            var st = state;
            if (st == null || view == null) return;
            string title, sub;
            if (!st.Has)
            {
                title = "Nada tocando";
                sub = string.IsNullOrEmpty(st.Device) ? "Dê play no celular" : st.Device + " · dê play no celular";
            }
            else
            {
                title = string.IsNullOrEmpty(st.Title) ? "Sem título" : st.Title;
                sub = string.Join(" · ", new[] { st.Artist, st.App }.Where(x => !string.IsNullOrEmpty(x)));
            }
            foreach (var t in view.Titles) t.Text = title;
            foreach (var t in view.Subtitles) t.Text = sub;
            foreach (var t in view.Combined) t.Text = st.Has && !string.IsNullOrEmpty(st.Artist) ? title + " · " + st.Artist : title;
            foreach (var g in view.PlayGlyphs) g.Text = st.Playing ? Ui.GPause : Ui.GPlay;
            var tt = st.Has ? st.Title + " — " + st.Artist : "Capsula Dock";
            if (tray != null) tray.Text = tt.Length > 63 ? tt.Substring(0, 63) : tt;
            // aviso do Windows quando a música troca
            if (st.Has && !string.IsNullOrEmpty(st.Title))
            {
                if (cfg.Notify && lastTitle != null && lastTitle != st.Title)
                    tray?.ShowBalloonTip(3000, st.Title, string.IsNullOrEmpty(st.Artist) ? st.App : st.Artist, System.Windows.Forms.ToolTipIcon.None);
                lastTitle = st.Title;
            }
            RenderProgress();
            RenderControls();
            if (queuePopup.IsOpen && st.Qv != queueShownFor) { var _ = FillQueue(); }
        }

        static string Time(long ms)
        {
            if (ms < 0) ms = 0;
            var s = ms / 1000;
            return s >= 3600 ? (s / 3600) + ":" + (s / 60 % 60).ToString("00") + ":" + (s % 60).ToString("00") : (s / 60) + ":" + (s % 60).ToString("00");
        }

        void RenderProgress()
        {
            var st = state;
            if (view == null) return;
            var ok = st != null && st.Has && st.Dur > 0;
            var pos = ok ? st.PosNow : 0;
            foreach (var p in view.Progress) p.Set(ok ? pos / (double)st.Dur : 0);
            foreach (var t in view.TimeNow) t.Text = ok ? Time(pos) : "";
            foreach (var t in view.TimeTotal) t.Text = ok ? Time(st.Dur) : "";
        }

        static void SetVisible(System.Collections.Generic.IEnumerable<UIElement> list, bool on)
        {
            foreach (var e in list) e.Visibility = on ? Visibility.Visible : Visibility.Collapsed;
        }

        void RenderControls()
        {
            var st = state;
            if (st == null || view == null) return;
            SetVisible(view.NeedScroll, st.CanScroll);
            SetVisible(view.NoScroll, !st.CanScroll);
            SetVisible(view.NeedLock, st.CanLock);
            SetVisible(view.NeedShot, st.CanShot);
            SetVisible(view.NeedNoise, st.Noise != -1);
            SetVisible(view.NeedBright, st.Bright >= 0);
            SetVisible(view.NeedTorchLevel, st.Torch && st.TorchMax > 1);
            SetVisible(view.NeedQueue, st.Has && st.QueueCount > 0);
            foreach (var t in view.TorchTiles) Ui.SetOn(t, st.Torch);
            foreach (var b in view.Brights) if (st.Bright >= 0) b.Set(st.Bright / 255.0);
            foreach (var b in view.TorchLevels) b.Set(st.TorchLevel / (double)st.TorchMax);
            foreach (var b in view.Volumes) if (st.Vol >= 0) b.Set(st.Vol / (double)st.VolMax);
            var idx = Array.IndexOf(Views.NoiseModes, st.Noise);
            foreach (var segs in view.NoiseSegs) Ui.MarkSeg(segs, idx);
            foreach (var l in view.NoiseLabels)
            {
                var b = l.Parent as Border;
                if (b != null) b.ToolTip = "Modo de ruído: " + (idx >= 0 ? Views.NoiseNames[idx] : "?") + " (clique para trocar)";
                l.Foreground = idx == 1 || idx == 2 ? new SolidColorBrush(Color.FromRgb(0x9A, 0xD1, 0xFF)) : Ui.White;
            }
        }
    }
}
