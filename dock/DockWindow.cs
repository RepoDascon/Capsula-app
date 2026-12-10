using System;
using System.IO;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Effects;
using System.Windows.Media.Imaging;
using System.Windows.Threading;

namespace CapsulaDock
{
    /// <summary>O dock: um mini player flutuante, sempre por cima, que controla a música do celular.</summary>
    public class DockWindow : Window
    {
        // ícones da fonte Segoe MDL2 Assets (vem no Windows 10 e 11)
        const string GPrev = "", GNext = "", GPlay = "", GPause = "", GMusic = "", GClose = "";
        static readonly FontFamily Icons = new FontFamily("Segoe MDL2 Assets");
        static readonly FontFamily Ui = new FontFamily("Segoe UI Variable Text, Segoe UI");
        static readonly Brush White = Brushes.White;
        static readonly Brush Soft = new SolidColorBrush(Color.FromArgb(0xB3, 0xFF, 0xFF, 0xFF));
        static readonly Brush Faint = new SolidColorBrush(Color.FromArgb(0x26, 0xFF, 0xFF, 0xFF));
        static readonly Brush Hover = new SolidColorBrush(Color.FromArgb(0x33, 0xFF, 0xFF, 0xFF));

        readonly Config cfg = Config.Load();
        readonly Border card;
        readonly Grid player;
        readonly StackPanel pair;
        // player
        readonly Border art;
        readonly TextBlock artGlyph, title, subtitle, playGlyph;
        readonly StackPanel info;
        readonly Grid progress;
        readonly Border progressFill;
        // pareamento
        readonly TextBlock pairStatus;
        readonly TextBox hostBox, codeBox;

        MediaState state;
        long artVersion = -1;
        bool closing;
        CancellationTokenSource cts = new CancellationTokenSource();
        System.Windows.Forms.NotifyIcon tray;
        readonly DispatcherTimer saveTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(600) };

        public DockWindow()
        {
            Title = "Capsula Dock";
            WindowStyle = WindowStyle.None;
            AllowsTransparency = true;
            Background = Brushes.Transparent;
            ResizeMode = ResizeMode.NoResize;
            ShowInTaskbar = false;
            SizeToContent = SizeToContent.WidthAndHeight;
            Topmost = cfg.Topmost;
            FontFamily = Ui;

            card = new Border
            {
                CornerRadius = new CornerRadius(18),
                Background = new SolidColorBrush(Color.FromArgb(0xF2, 0x1C, 0x1B, 0x21)),
                BorderBrush = new SolidColorBrush(Color.FromArgb(0x22, 0xFF, 0xFF, 0xFF)),
                BorderThickness = new Thickness(1),
                Margin = new Thickness(14),
                Effect = new DropShadowEffect { BlurRadius = 22, ShadowDepth = 3, Opacity = 0.45, Color = Colors.Black },
            };
            var root = new Grid();
            card.Child = root;
            Content = card;

            // ---------- player ----------
            player = new Grid { Margin = new Thickness(10) };
            player.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            player.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            player.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            player.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            player.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });

            art = new Border { Width = 56, Height = 56, CornerRadius = new CornerRadius(12), Background = Faint, ClipToBounds = true };
            artGlyph = new TextBlock
            {
                Text = GMusic, FontFamily = Icons, FontSize = 22, Foreground = Soft,
                HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center,
            };
            art.Child = artGlyph;
            Grid.SetColumn(art, 0);
            player.Children.Add(art);

            info = new StackPanel { Width = 170, Margin = new Thickness(12, 0, 8, 0), VerticalAlignment = VerticalAlignment.Center };
            title = new TextBlock { Foreground = White, FontSize = 14, FontWeight = FontWeights.SemiBold, TextTrimming = TextTrimming.CharacterEllipsis, Text = "Capsula" };
            subtitle = new TextBlock { Foreground = Soft, FontSize = 12, TextTrimming = TextTrimming.CharacterEllipsis, Margin = new Thickness(0, 2, 0, 0), Text = "Conectando…" };
            info.Children.Add(title);
            info.Children.Add(subtitle);
            Grid.SetColumn(info, 1);
            player.Children.Add(info);

            var controls = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center };
            controls.Children.Add(IconButton(GPrev, 34, false, () => Cmd("prev")));
            var play = IconButton(GPlay, 42, true, () =>
            {
                Cmd("toggle");
                if (state != null)
                {
                    // resposta imediata; o celular confirma em seguida
                    state.Pos = state.PosNow;
                    state.ReceivedAt = DateTime.UtcNow;
                    state.Playing = !state.Playing;
                    Render();
                }
            });
            playGlyph = (TextBlock)((Border)play).Child;
            play.Margin = new Thickness(6, 0, 6, 0);
            controls.Children.Add(play);
            controls.Children.Add(IconButton(GNext, 34, false, () => Cmd("next")));
            Grid.SetColumn(controls, 2);
            player.Children.Add(controls);

            // barra de progresso (clique para pular)
            progress = new Grid { Height = 10, Margin = new Thickness(0, 8, 0, -4), Cursor = Cursors.Hand, Background = Brushes.Transparent };
            progress.Children.Add(new Border { Height = 3, CornerRadius = new CornerRadius(1.5), Background = Faint, VerticalAlignment = VerticalAlignment.Center });
            progressFill = new Border
            {
                Height = 3, CornerRadius = new CornerRadius(1.5), Background = White,
                HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Center, Width = 0,
            };
            progress.Children.Add(progressFill);
            progress.MouseLeftButtonDown += (s, e) =>
            {
                e.Handled = true;
                if (state == null || state.Dur <= 0) return;
                var ms = (long)(e.GetPosition(progress).X / progress.ActualWidth * state.Dur);
                state.Pos = ms;
                state.ReceivedAt = DateTime.UtcNow;
                Cmd("seek", ms);
                Render();
            };
            Grid.SetRow(progress, 1);
            Grid.SetColumnSpan(progress, 3);
            player.Children.Add(progress);
            root.Children.Add(player);

            // ---------- pareamento ----------
            pair = new StackPanel { Width = 300, Margin = new Thickness(16), Visibility = Visibility.Collapsed };
            var head = new DockPanel();
            var close = IconButton(GClose, 26, false, () => { if (cfg.Paired) ShowPlayer(); });
            DockPanel.SetDock(close, Dock.Right);
            head.Children.Add(close);
            head.Children.Add(new TextBlock { Text = "Conectar ao celular", Foreground = White, FontSize = 15, FontWeight = FontWeights.SemiBold, VerticalAlignment = VerticalAlignment.Center });
            pair.Children.Add(head);
            pairStatus = new TextBlock { Foreground = Soft, FontSize = 12, TextWrapping = TextWrapping.Wrap, Margin = new Thickness(0, 6, 0, 10) };
            pair.Children.Add(pairStatus);
            pair.Children.Add(Label("Endereço do celular"));
            hostBox = MakeInput();
            pair.Children.Add(hostBox);
            pair.Children.Add(Label("Código (na Cápsula: Controle pelo PC)"));
            codeBox = MakeInput();
            codeBox.FontSize = 18;
            codeBox.MaxLength = 7;
            codeBox.KeyDown += (s, e) => { if (e.Key == Key.Enter) Connect(); };
            pair.Children.Add(codeBox);
            var buttons = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 12, 0, 0), HorizontalAlignment = HorizontalAlignment.Right };
            buttons.Children.Add(TextButton("Procurar de novo", false, () => Discover()));
            buttons.Children.Add(TextButton("Conectar", true, () => Connect()));
            pair.Children.Add(buttons);
            root.Children.Add(pair);

            // ---------- janela ----------
            card.MouseLeftButtonDown += (s, e) => { try { DragMove(); } catch { } };
            card.MouseWheel += (s, e) => Cmd(e.Delta > 0 ? "volup" : "voldown");
            card.ContextMenu = BuildMenu();
            LocationChanged += (s, e) => { saveTimer.Stop(); saveTimer.Start(); };
            saveTimer.Tick += (s, e) =>
            {
                saveTimer.Stop();
                cfg.Left = Left;
                cfg.Top = Top;
                cfg.Save();
            };
            Loaded += (s, e) => PlaceOnScreen();
            Closing += (s, e) => { if (!closing) { e.Cancel = true; Hide(); } };

            var tick = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(250) };
            tick.Tick += (s, e) => RenderProgress();
            tick.Start();

            SetupTray();
            ApplyCompact();
            if (cfg.Paired) ShowPlayer(); else ShowPair();
            Loop();
        }

        // ---------- montagem da interface ----------

        static TextBlock Label(string t) => new TextBlock { Text = t, Foreground = Soft, FontSize = 11, Margin = new Thickness(2, 6, 0, 3) };

        static TextBox MakeInput() => new TextBox
        {
            Background = new SolidColorBrush(Color.FromArgb(0x22, 0xFF, 0xFF, 0xFF)),
            Foreground = White, CaretBrush = White, BorderThickness = new Thickness(0),
            Padding = new Thickness(8, 6, 8, 6), FontSize = 13,
        };

        /// <summary>Botão redondo com ícone (o de play é branco com ícone preto).</summary>
        static Border IconButton(string glyph, double size, bool primary, Action onClick)
        {
            var tb = new TextBlock
            {
                Text = glyph, FontFamily = Icons, FontSize = size * 0.42,
                Foreground = primary ? Brushes.Black : White,
                HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center,
            };
            var normal = primary ? (Brush)White : Brushes.Transparent;
            var b = new Border
            {
                Width = size, Height = size, CornerRadius = new CornerRadius(size / 2),
                Background = normal, Child = tb, Cursor = Cursors.Hand,
            };
            b.MouseEnter += (s, e) => b.Background = primary ? new SolidColorBrush(Color.FromRgb(0xE6, 0xE6, 0xE6)) : Hover;
            b.MouseLeave += (s, e) => b.Background = normal;
            b.MouseLeftButtonDown += (s, e) => e.Handled = true; // não arrasta a janela
            b.MouseLeftButtonUp += (s, e) => { e.Handled = true; onClick(); };
            return b;
        }

        static Border TextButton(string text, bool primary, Action onClick)
        {
            var normal = primary ? (Brush)White : Faint;
            var b = new Border
            {
                CornerRadius = new CornerRadius(14), Padding = new Thickness(14, 6, 14, 6), Margin = new Thickness(8, 0, 0, 0),
                Background = normal, Cursor = Cursors.Hand,
                Child = new TextBlock { Text = text, Foreground = primary ? Brushes.Black : White, FontSize = 12, FontWeight = FontWeights.SemiBold },
            };
            b.MouseEnter += (s, e) => b.Opacity = 0.85;
            b.MouseLeave += (s, e) => b.Opacity = 1;
            b.MouseLeftButtonDown += (s, e) => e.Handled = true;
            b.MouseLeftButtonUp += (s, e) => { e.Handled = true; onClick(); };
            return b;
        }

        ContextMenu BuildMenu()
        {
            var m = new ContextMenu();
            var top = new MenuItem { Header = "Sempre por cima", IsCheckable = true, IsChecked = cfg.Topmost };
            top.Click += (s, e) => { cfg.Topmost = top.IsChecked; Topmost = cfg.Topmost; cfg.Save(); };
            var compact = new MenuItem { Header = "Modo compacto", IsCheckable = true, IsChecked = cfg.Compact };
            compact.Click += (s, e) => { cfg.Compact = compact.IsChecked; cfg.Save(); ApplyCompact(); };
            var auto = new MenuItem { Header = "Iniciar com o Windows", IsCheckable = true, IsChecked = Config.AutoStart };
            auto.Click += (s, e) => Config.AutoStart = auto.IsChecked;
            var repair = new MenuItem { Header = "Conectar a outro celular…" };
            repair.Click += (s, e) => ShowPair();
            var hide = new MenuItem { Header = "Esconder (fica na bandeja)" };
            hide.Click += (s, e) => Hide();
            var exit = new MenuItem { Header = "Sair" };
            exit.Click += (s, e) => Quit();
            m.Items.Add(top);
            m.Items.Add(compact);
            m.Items.Add(auto);
            m.Items.Add(new Separator());
            m.Items.Add(repair);
            m.Items.Add(hide);
            m.Items.Add(exit);
            return m;
        }

        void SetupTray()
        {
            tray = new System.Windows.Forms.NotifyIcon
            {
                Text = "Capsula Dock",
                Visible = true,
            };
            try { tray.Icon = System.Drawing.Icon.ExtractAssociatedIcon(System.Reflection.Assembly.GetExecutingAssembly().Location); }
            catch { tray.Icon = System.Drawing.SystemIcons.Application; }
            var menu = new System.Windows.Forms.ContextMenuStrip();
            menu.Items.Add("Mostrar / esconder", null, (s, e) => ToggleVisible());
            menu.Items.Add("Conectar a outro celular…", null, (s, e) => { Show(); ShowPair(); });
            menu.Items.Add("Sair", null, (s, e) => Quit());
            tray.ContextMenuStrip = menu;
            tray.MouseClick += (s, e) => { if (e.Button == System.Windows.Forms.MouseButtons.Left) ToggleVisible(); };
        }

        void ToggleVisible()
        {
            if (IsVisible) Hide();
            else { Show(); Activate(); }
        }

        void Quit()
        {
            closing = true;
            cts.Cancel();
            cfg.Left = Left;
            cfg.Top = Top;
            cfg.Save();
            if (tray != null) { tray.Visible = false; tray.Dispose(); }
            Application.Current.Shutdown();
        }

        void PlaceOnScreen()
        {
            var wa = SystemParameters.WorkArea;
            if (double.IsNaN(cfg.Left) || double.IsNaN(cfg.Top) ||
                cfg.Left < SystemParameters.VirtualScreenLeft - 50 || cfg.Top < SystemParameters.VirtualScreenTop - 50 ||
                cfg.Left > SystemParameters.VirtualScreenLeft + SystemParameters.VirtualScreenWidth - 80 ||
                cfg.Top > SystemParameters.VirtualScreenTop + SystemParameters.VirtualScreenHeight - 60)
            {
                // canto inferior direito, acima da barra de tarefas
                Left = wa.Right - ActualWidth - 8;
                Top = wa.Bottom - ActualHeight - 8;
            }
            else
            {
                Left = cfg.Left;
                Top = cfg.Top;
            }
        }

        void ApplyCompact()
        {
            info.Visibility = cfg.Compact ? Visibility.Collapsed : Visibility.Visible;
            progress.Visibility = cfg.Compact ? Visibility.Collapsed : Visibility.Visible;
            art.Width = art.Height = cfg.Compact ? 42 : 56;
            art.Margin = new Thickness(0, 0, cfg.Compact ? 8 : 0, 0);
        }

        void ShowPlayer()
        {
            pair.Visibility = Visibility.Collapsed;
            player.Visibility = Visibility.Visible;
            Render();
        }

        void ShowPair(string message = null)
        {
            player.Visibility = Visibility.Collapsed;
            pair.Visibility = Visibility.Visible;
            hostBox.Text = cfg.Host;
            codeBox.Text = "";
            pairStatus.Text = message ?? "Na Cápsula, abra Controle pelo PC e ligue a opção. O celular e o PC precisam estar no mesmo Wi-Fi.";
            if (string.IsNullOrEmpty(cfg.Host)) Discover();
            codeBox.Focus();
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
            var host = hostBox.Text.Trim();
            var code = new string(codeBox.Text.Where(char.IsDigit).ToArray());
            if (host.Length == 0 || code.Length == 0)
            {
                pairStatus.Text = "Preencha o endereço e o código.";
                return;
            }
            var test = new Config { Host = host, Port = cfg.Port, Code = code };
            pairStatus.Text = "Conectando…";
            var name = await Link.Hello(test);
            if (name == null)
            {
                pairStatus.Text = "Não deu certo. Confira o código e se a opção está ligada na Cápsula, com os dois no mesmo Wi-Fi.";
                return;
            }
            cfg.Host = host;
            cfg.Code = code;
            cfg.Device = name;
            cfg.Save();
            ShowPlayer();
            // recomeça a escuta já com os novos dados
            cts.Cancel();
        }

        // ---------- comunicação ----------

        void Cmd(string c, long? ms = null)
        {
            if (cfg.Paired) Link.Command(cfg, c, ms);
        }

        async void Loop()
        {
            long version = -1;
            int fails = 0;
            while (!closing)
            {
                if (!cfg.Paired || pair.Visibility == Visibility.Visible)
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
                    // reconectou com outros dados (novo pareamento): recomeça na hora
                    version = -1;
                }
                catch (Exception)
                {
                    if (closing) break;
                    version = -1;
                    fails++;
                    state = null;
                    title.Text = "Sem conexão com o celular";
                    subtitle.Text = "Confira o Wi-Fi e a Cápsula. Tentando de novo…";
                    // o endereço do celular pode ter mudado: procura de novo pelo nome
                    if (fails % 3 == 0)
                    {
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

        async void LoadArt(long v)
        {
            artVersion = v;
            if (v == 0)
            {
                art.Background = Faint;
                art.Child = artGlyph;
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
                art.Background = new ImageBrush(img) { Stretch = Stretch.UniformToFill };
                art.Child = null;
            }
            catch { }
        }

        void Render()
        {
            var st = state;
            if (st == null) return;
            if (!st.Has)
            {
                title.Text = "Nada tocando";
                subtitle.Text = string.IsNullOrEmpty(st.Device) ? "Dê play no celular" : st.Device + " · dê play no celular";
            }
            else
            {
                title.Text = string.IsNullOrEmpty(st.Title) ? "Sem título" : st.Title;
                subtitle.Text = string.Join(" · ", new[] { st.Artist, st.App }.Where(x => !string.IsNullOrEmpty(x)));
            }
            playGlyph.Text = st.Playing ? GPause : GPlay;
            if (tray != null)
            {
                var t = st.Has ? st.Title + " — " + st.Artist : "Capsula Dock";
                tray.Text = t.Length > 63 ? t.Substring(0, 63) : t;
            }
            RenderProgress();
        }

        void RenderProgress()
        {
            var st = state;
            var w = progress.ActualWidth;
            if (st == null || !st.Has || st.Dur <= 0 || w <= 0) { progressFill.Width = 0; return; }
            progressFill.Width = Math.Max(0, Math.Min(w, w * st.PosNow / (double)st.Dur));
        }
    }
}
