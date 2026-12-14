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
    /// <summary>O dock: um mini player flutuante, sempre por cima, que controla a música do celular.</summary>
    public class DockWindow : Window
    {
        // ícones da fonte Segoe MDL2 Assets (vem no Windows 10 e 11)
        const string GPrev = "", GNext = "", GPlay = "", GPause = "", GMusic = "",
            GClose = "", GVolume = "", GMute = "", GMore = "\uE712",
            GLight = "\uE82F", GShot = "\uE722", GLock = "\uE72E", GBright = "\uE706",
            GUp = "\uE70E", GDown = "\uE70D", GQueue = "\uE8FD",
            GHeart = "\uEB51", GBack = "\uE72B", GHome = "\uE80F", GRecents = "\uE7C4", GNotifs = "\uE91C", GQuick = "\uE713";
        static readonly FontFamily Icons = new FontFamily("Segoe MDL2 Assets");
        static readonly FontFamily Ui = new FontFamily("Segoe UI Variable Text, Segoe UI");
        static readonly Brush White = Brushes.White;
        static readonly Brush Soft = new SolidColorBrush(Color.FromArgb(0xB3, 0xFF, 0xFF, 0xFF));
        static readonly Brush Faint = new SolidColorBrush(Color.FromArgb(0x26, 0xFF, 0xFF, 0xFF));
        static readonly Brush Hover = new SolidColorBrush(Color.FromArgb(0x33, 0xFF, 0xFF, 0xFF));
        static readonly Color BaseColor = Color.FromArgb(0xF2, 0x1C, 0x1B, 0x21);

        readonly Config cfg = Config.Load();
        readonly Border card;
        readonly SolidColorBrush cardBrush = new SolidColorBrush(BaseColor);
        readonly Grid player;
        readonly StackPanel pair;
        // player
        readonly Border art;
        readonly TextBlock artGlyph, title, subtitle, playGlyph, volGlyph;
        readonly StackPanel info;
        readonly Grid progress, volumeRow, volumeBar;
        readonly Border progressFill, volumeFill;
        // pareamento
        readonly TextBlock pairStatus;
        readonly TextBox hostBox, codeBox;
        // controles do painel da Cápsula
        readonly StackPanel panel, noiseRow;
        readonly Border tileTorch, tileShot;
        readonly Border tab, tabLock, tabSep;
        readonly StackPanel tabVideo, tabNav;
        DateTime wheelAt = DateTime.MinValue;
        // fila
        readonly Border queueButton;
        readonly System.Windows.Controls.Primitives.Popup queuePopup;
        readonly StackPanel queueList;
        long queueShownFor = -1;
        readonly StackPanel tabBox;
        readonly Border[] noiseSegs = new Border[3];
        readonly System.Collections.Generic.List<Border> panelTiles = new System.Collections.Generic.List<Border>();
        static readonly string[] NoiseLong = { "Desligado", "Ambiente", "Cancelar ruído" };
        static readonly string[] NoiseShort = { "Off", "Amb.", "ANC" };
        readonly Grid brightRow, torchRow;
        readonly SliderBar brightBar, torchBar;
        // menu
        MenuItem updateItem, anchorMenu, checkItem;
        bool checking;

        MediaState state;
        long artVersion = -1;
        string lastTitle;
        bool closing, draggingVolume;
        DateTime volumeSentAt = DateTime.MinValue;
        int volumeLocal = -1;
        Color? albumTint;
        CancellationTokenSource cts = new CancellationTokenSource();
        System.Windows.Forms.NotifyIcon tray;
        UpdateInfo update;
        readonly DispatcherTimer saveTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(600) };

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
            FontFamily = Ui;

            card = new Border
            {
                CornerRadius = new CornerRadius(18),
                Background = cardBrush,
                BorderBrush = new SolidColorBrush(Color.FromArgb(0x22, 0xFF, 0xFF, 0xFF)),
                BorderThickness = new Thickness(1),
            };
            var root = new Grid();
            card.Child = root;

            // aba presa no alto à direita do dock: bloquear a tela e rolar vídeos
            // linha 1: bloquear │ vídeos (anterior, pausar, próximo, curtir, −10 s, +10 s)
            // linha 2: navegar pelo celular (voltar, início, recentes, notificações, ajustes rápidos)
            tabBox = new StackPanel { Margin = new Thickness(4, 3, 4, 2) };
            var row1 = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Right };
            tabLock = Tip(IconButton(GLock, 30, false, () => Cmd("lock")), "Bloquear a tela do celular");
            tabSep = new Border { Width = 1, Margin = new Thickness(4, 7, 4, 7), Background = Faint };
            tabVideo = new StackPanel { Orientation = Orientation.Horizontal };
            tabVideo.Children.Add(Tip(IconButton(GUp, 30, false, () => Cmd("scrollPrev")), "Vídeo anterior (Ctrl+Alt+PgUp ou rodinha para cima)"));
            tabVideo.Children.Add(Tip(IconButton(GPause, 30, false, () => Cmd("scrollTap")), "Pausar/continuar o vídeo"));
            tabVideo.Children.Add(Tip(IconButton(GDown, 30, false, () => Cmd("scrollNext")), "Próximo vídeo (Ctrl+Alt+PgDn ou rodinha para baixo)"));
            tabVideo.Children.Add(Tip(IconButton(GHeart, 30, false, () => Cmd("like")), "Curtir (dois toques no vídeo)"));
            tabVideo.Children.Add(Tip(TextIconButton("−10", 30, () => Cmd("seekBack")), "Voltar 10 s (YouTube)"));
            tabVideo.Children.Add(Tip(TextIconButton("+10", 30, () => Cmd("seekFwd")), "Avançar 10 s (YouTube)"));
            row1.Children.Add(tabLock);
            row1.Children.Add(tabSep);
            row1.Children.Add(tabVideo);
            tabNav = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Right };
            tabNav.Children.Add(Tip(IconButton(GBack, 30, false, () => Cmd("navBack")), "Voltar"));
            tabNav.Children.Add(Tip(IconButton(GHome, 30, false, () => Cmd("navHome")), "Tela inicial"));
            tabNav.Children.Add(Tip(IconButton(GRecents, 30, false, () => Cmd("navRecents")), "Apps recentes"));
            tabNav.Children.Add(Tip(IconButton(GNotifs, 30, false, () => Cmd("navNotifs")), "Notificações"));
            tabNav.Children.Add(Tip(IconButton(GQuick, 30, false, () => Cmd("navQuick")), "Configurações rápidas"));
            tabBox.Children.Add(row1);
            tabBox.Children.Add(tabNav);
            tab = new Border
            {
                Background = cardBrush,
                BorderBrush = card.BorderBrush,
                BorderThickness = new Thickness(1, 1, 1, 0),
                CornerRadius = new CornerRadius(14, 14, 0, 0),
                HorizontalAlignment = HorizontalAlignment.Right,
                // fica na parte reta do topo do card e encosta nele (sem fresta)
                Margin = new Thickness(0, 0, 20, -1),
                Child = tabBox,
                Visibility = Visibility.Collapsed,
            };
            var stack = new StackPanel
            {
                Margin = new Thickness(14),
                Effect = new DropShadowEffect { BlurRadius = 22, ShadowDepth = 3, Opacity = 0.45, Color = Colors.Black },
            };
            stack.Children.Add(tab);
            stack.Children.Add(card);
            Content = stack;

            // lista das próximas músicas (abre por cima ou por baixo do dock)
            queueList = new StackPanel { Margin = new Thickness(6) };
            queuePopup = new System.Windows.Controls.Primitives.Popup
            {
                AllowsTransparency = true,
                StaysOpen = false,
                PlacementTarget = card,
                Child = new Border
                {
                    Background = new SolidColorBrush(Color.FromArgb(0xF5, 0x1C, 0x1B, 0x21)),
                    BorderBrush = new SolidColorBrush(Color.FromArgb(0x22, 0xFF, 0xFF, 0xFF)),
                    BorderThickness = new Thickness(1),
                    CornerRadius = new CornerRadius(14),
                    Width = 320,
                    Margin = new Thickness(0, 6, 0, 6),
                    Child = new ScrollViewer { MaxHeight = 360, VerticalScrollBarVisibility = ScrollBarVisibility.Auto, Content = queueList },
                },
            };

            // ---------- player ----------
            player = new Grid { Margin = new Thickness(10) };
            for (int i = 0; i < 3; i++) player.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            for (int i = 0; i < 3; i++) player.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });

            art = new Border { Width = 56, Height = 56, CornerRadius = new CornerRadius(12), Background = Faint, ClipToBounds = true };
            artGlyph = new TextBlock
            {
                Text = GMusic, FontFamily = Icons, FontSize = 22, Foreground = Soft,
                HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center,
            };
            art.Child = artGlyph;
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
            var play = IconButton(GPlay, 42, true, TogglePlay);
            playGlyph = (TextBlock)play.Child;
            play.Margin = new Thickness(6, 0, 6, 0);
            controls.Children.Add(play);
            controls.Children.Add(IconButton(GNext, 34, false, () => Cmd("next")));
            queueButton = IconButton(GQueue, 28, false, ToggleQueue);
            queueButton.ToolTip = "Próximas da fila";
            queueButton.Visibility = Visibility.Collapsed;
            controls.Children.Add(queueButton);
            controls.Children.Add(IconButton(GMore, 28, false, () =>
            {
                cfg.ShowControls = !cfg.ShowControls;
                cfg.Save();
                ApplyCompact();
            }));
            Grid.SetColumn(controls, 2);
            player.Children.Add(controls);

            // barra de progresso (clique para pular)
            progress = Bar(out progressFill);
            progress.Margin = new Thickness(0, 8, 0, -2);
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

            // volume do celular (arraste na barra; o ícone silencia)
            volumeRow = new Grid { Margin = new Thickness(0, 6, 0, -2) };
            volumeRow.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            volumeRow.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            var volButton = IconButton(GVolume, 26, false, () => Cmd("mute"));
            volGlyph = (TextBlock)volButton.Child;
            volumeRow.Children.Add(volButton);
            volumeBar = Bar(out volumeFill);
            volumeBar.Margin = new Thickness(6, 0, 4, 0);
            Grid.SetColumn(volumeBar, 1);
            volumeRow.Children.Add(volumeBar);
            volumeBar.MouseLeftButtonDown += (s, e) =>
            {
                e.Handled = true;
                draggingVolume = true;
                volumeBar.CaptureMouse();
                SetVolumeFrom(e.GetPosition(volumeBar).X, false);
            };
            volumeBar.MouseMove += (s, e) => { if (draggingVolume) SetVolumeFrom(e.GetPosition(volumeBar).X, false); };
            volumeBar.MouseLeftButtonUp += (s, e) =>
            {
                if (!draggingVolume) return;
                e.Handled = true;
                SetVolumeFrom(e.GetPosition(volumeBar).X, true);
                draggingVolume = false;
                volumeBar.ReleaseMouseCapture();
            };
            Grid.SetRow(volumeRow, 2);
            Grid.SetColumnSpan(volumeRow, 3);
            player.Children.Add(volumeRow);

            // painel de controles (os mesmos da Cápsula aberta)
            player.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            panel = new StackPanel { Margin = new Thickness(0, 10, 0, 0) };
            var tiles = new UniformGrid { Rows = 1 };
            tileTorch = Tile(GLight, "Lanterna", () => Cmd("torch"));
            tileShot = Tile(GShot, "Captura", () => Cmd("shot"));
            tiles.Children.Add(tileTorch);
            tiles.Children.Add(tileShot);
            panelTiles.AddRange(new[] { tileTorch, tileShot });
            panel.Children.Add(tiles);
            // lanterna (intensidade)
            torchBar = new SliderBar(Faint, White) { Changed = (f, fin) => { if (state != null) Cmd("torchLevel", (long)Math.Max(1, Math.Round(f * state.TorchMax))); } };
            torchRow = SliderRow(GLight, torchBar);
            panel.Children.Add(torchRow);
            // brilho
            brightBar = new SliderBar(Faint, White) { Changed = (f, fin) => Cmd("bright", (long)Math.Max(1, Math.Round(f * 255))) };
            brightRow = SliderRow(GBright, brightBar);
            panel.Children.Add(brightRow);
            // modo de ruído dos Galaxy Buds
            noiseRow = new StackPanel { Margin = new Thickness(0, 8, 0, 0) };
            var seg = new Border { CornerRadius = new CornerRadius(16), Background = Faint, Padding = new Thickness(3) };
            var segGrid = new UniformGrid { Rows = 1 };
            var modes = new[] { 0, 2, 1 }; // desligado, ambiente, cancelar
            var names = NoiseLong;
            for (int i = 0; i < 3; i++)
            {
                var mode = modes[i];
                var b = new Border
                {
                    CornerRadius = new CornerRadius(13), Padding = new Thickness(6, 5, 6, 5), Cursor = Cursors.Hand, Background = Brushes.Transparent,
                    Child = new TextBlock { Text = names[i], Foreground = White, FontSize = 11.5, HorizontalAlignment = HorizontalAlignment.Center },
                };
                b.MouseLeftButtonDown += (s, e) => e.Handled = true;
                b.MouseLeftButtonUp += (s, e) =>
                {
                    e.Handled = true;
                    Cmd("noise", mode);
                    if (state != null) { state.Noise = mode; Render(); }
                };
                noiseSegs[i] = b;
                segGrid.Children.Add(b);
            }
            seg.Child = segGrid;
            noiseRow.Children.Add(seg);
            panel.Children.Add(noiseRow);
            Grid.SetRow(panel, 3);
            Grid.SetColumnSpan(panel, 3);
            player.Children.Add(panel);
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
            MouseButtonEventHandler drag = (s, e) =>
            {
                // arrastar solta a posição fixa
                if (cfg.Anchor != "FREE") { cfg.Anchor = "FREE"; cfg.Save(); RefreshAnchorMenu(); }
                try { DragMove(); } catch { }
            };
            card.MouseLeftButtonDown += drag;
            tab.MouseLeftButtonDown += drag;
            tab.MouseWheel += (s, e) =>
            {
                // sobre a aba, a rodinha rola os vídeos (um por vez); no resto do dock, é volume
                e.Handled = true;
                if (state == null || !state.CanScroll || (DateTime.UtcNow - wheelAt).TotalMilliseconds < 450) return;
                wheelAt = DateTime.UtcNow;
                Cmd(e.Delta < 0 ? "scrollNext" : "scrollPrev");
            };
            card.MouseWheel += (s, e) => Cmd(e.Delta > 0 ? "volup" : "voldown");
            card.ContextMenu = BuildMenu();
            tab.ContextMenu = card.ContextMenu;
            LocationChanged += (s, e) => { saveTimer.Stop(); saveTimer.Start(); };
            SizeChanged += (s, e) => ApplyAnchor();
            saveTimer.Tick += (s, e) =>
            {
                saveTimer.Stop();
                cfg.Left = Left;
                cfg.Top = Top;
                cfg.Save();
            };
            Loaded += (s, e) => PlaceOnScreen();
            SourceInitialized += (s, e) =>
            {
                HwndSource.FromHwnd(new WindowInteropHelper(this).Handle)?.AddHook(WndProc);
                SetHotkeys(cfg.Hotkeys);
                if (cfg.MediaKeys) SetMediaKeys(true);
            };
            Microsoft.Win32.SystemEvents.DisplaySettingsChanged += (s, e) => Dispatcher.BeginInvoke(new Action(ApplyAnchor));
            Closing += (s, e) => { if (!closing) { e.Cancel = true; Hide(); } };

            var tick = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(250) };
            tick.Tick += (s, e) => { RenderProgress(); if (!draggingVolume) RenderVolume(); };
            tick.Start();

            SetupTray();
            ApplyCompact();
            if (cfg.Paired) ShowPlayer(); else ShowPair();
            Loop();
            CheckUpdates();
            if (justUpdated)
                tray?.ShowBalloonTip(4000, "Capsula Dock atualizado", "Agora na versão " + Updater.CurrentText + ".", System.Windows.Forms.ToolTipIcon.Info);
        }

        // ---------- montagem da interface ----------

        static TextBlock Label(string t) => new TextBlock { Text = t, Foreground = Soft, FontSize = 11, Margin = new Thickness(2, 6, 0, 3) };

        static TextBox MakeInput() => new TextBox
        {
            Background = new SolidColorBrush(Color.FromArgb(0x22, 0xFF, 0xFF, 0xFF)),
            Foreground = White, CaretBrush = White, BorderThickness = new Thickness(0),
            Padding = new Thickness(8, 6, 8, 6), FontSize = 13,
        };

        /// <summary>Barra fina (trilho + preenchimento) com área de clique maior.</summary>
        static Grid Bar(out Border fill)
        {
            var g = new Grid { Height = 12, Cursor = Cursors.Hand, Background = Brushes.Transparent };
            g.Children.Add(new Border { Height = 4, CornerRadius = new CornerRadius(2), Background = Faint, VerticalAlignment = VerticalAlignment.Center });
            fill = new Border
            {
                Height = 4, CornerRadius = new CornerRadius(2), Background = White,
                HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Center, Width = 0,
            };
            g.Children.Add(fill);
            return g;
        }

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

        /// <summary>Botão quadrado do painel (ícone + nome); aceso = fundo branco.</summary>
        static Border Tile(string glyph, string label, Action onClick)
        {
            var sp = new StackPanel { HorizontalAlignment = HorizontalAlignment.Center };
            sp.Children.Add(new TextBlock { Text = glyph, FontFamily = Icons, FontSize = 16, Foreground = White, HorizontalAlignment = HorizontalAlignment.Center });
            sp.Children.Add(new TextBlock { Text = label, FontSize = 10.5, Foreground = Soft, Margin = new Thickness(0, 3, 0, 0), HorizontalAlignment = HorizontalAlignment.Center });
            var b = new Border
            {
                CornerRadius = new CornerRadius(12), Background = Faint, Padding = new Thickness(4, 8, 4, 7),
                Margin = new Thickness(3, 0, 3, 0), Cursor = Cursors.Hand, Child = sp,
            };
            b.MouseEnter += (s, e) => b.Opacity = 0.85;
            b.MouseLeave += (s, e) => b.Opacity = 1;
            b.MouseLeftButtonDown += (s, e) => e.Handled = true;
            b.MouseLeftButtonUp += (s, e) => { e.Handled = true; onClick(); };
            return b;
        }

        static void SetTile(Border t, bool on)
        {
            t.Background = on ? White : Faint;
            var sp = (StackPanel)t.Child;
            ((TextBlock)sp.Children[0]).Foreground = on ? Brushes.Black : White;
            ((TextBlock)sp.Children[1]).Foreground = on ? new SolidColorBrush(Color.FromArgb(0xB3, 0, 0, 0)) : Soft;
        }

        static Grid SliderRow(string glyph, SliderBar bar)
        {
            var g = new Grid { Margin = new Thickness(4, 8, 4, 0) };
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            g.Children.Add(new TextBlock { Text = glyph, FontFamily = Icons, FontSize = 13, Foreground = Soft, VerticalAlignment = VerticalAlignment.Center, Width = 22 });
            bar.Root.Margin = new Thickness(6, 0, 0, 0);
            Grid.SetColumn(bar.Root, 1);
            g.Children.Add(bar.Root);
            return g;
        }

        // ---------- fila ----------

        async void ToggleQueue()
        {
            if (queuePopup.IsOpen) { queuePopup.IsOpen = false; return; }
            // abre para o lado com espaço: dock embaixo → lista para cima
            var bottomHalf = Top + ActualHeight / 2 > SystemParameters.WorkArea.Top + SystemParameters.WorkArea.Height / 2;
            queuePopup.Placement = bottomHalf ? System.Windows.Controls.Primitives.PlacementMode.Top
                : System.Windows.Controls.Primitives.PlacementMode.Bottom;
            queueList.Children.Clear();
            queueList.Children.Add(new TextBlock { Text = "Carregando a fila…", Foreground = Soft, FontSize = 12, Margin = new Thickness(10, 8, 10, 8) });
            queuePopup.IsOpen = true;
            await FillQueue();
        }

        async Task FillQueue()
        {
            var st = state;
            queueShownFor = st?.Qv ?? -1;
            var items = await Link.Queue(cfg);
            queueList.Children.Clear();
            queueList.Children.Add(new TextBlock
            {
                Text = "A seguir", Foreground = Soft, FontSize = 11, FontWeight = FontWeights.SemiBold, Margin = new Thickness(10, 6, 10, 4),
            });
            if (items.Count == 0)
            {
                queueList.Children.Add(new TextBlock
                {
                    Text = "Este app não mostra a fila.", Foreground = Soft, FontSize = 12, Margin = new Thickness(10, 4, 10, 8),
                });
                return;
            }
            foreach (var it in items)
            {
                var id = it.Id;
                var sp = new StackPanel();
                sp.Children.Add(new TextBlock { Text = it.Title, Foreground = White, FontSize = 13, TextTrimming = TextTrimming.CharacterEllipsis });
                if (!string.IsNullOrEmpty(it.Artist))
                    sp.Children.Add(new TextBlock { Text = it.Artist, Foreground = Soft, FontSize = 11, TextTrimming = TextTrimming.CharacterEllipsis });
                var row = new Border
                {
                    CornerRadius = new CornerRadius(10), Padding = new Thickness(10, 6, 10, 6), Cursor = Cursors.Hand,
                    Background = Brushes.Transparent, Child = sp, ToolTip = "Tocar agora",
                };
                row.MouseEnter += (s, e) => row.Background = Hover;
                row.MouseLeave += (s, e) => row.Background = Brushes.Transparent;
                row.MouseLeftButtonUp += (s, e) =>
                {
                    Cmd("queue", id);
                    queuePopup.IsOpen = false;
                };
                queueList.Children.Add(row);
            }
        }

        static Border Tip(Border b, string tip)
        {
            b.ToolTip = tip;
            return b;
        }

        /// <summary>Botão redondo com texto curto no lugar do ícone (ex.: "+10").</summary>
        static Border TextIconButton(string text, double size, Action onClick)
        {
            var b = IconButton(text, size, false, onClick);
            var tb = (TextBlock)b.Child;
            tb.FontFamily = Ui;
            tb.FontSize = 11;
            tb.FontWeight = FontWeights.SemiBold;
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

        static readonly string[][] Anchors =
        {
            new[] { "FREE", "Livre (arrastar)" },
            new[] { "TL", "Em cima, à esquerda" },
            new[] { "TC", "Em cima, no meio" },
            new[] { "TR", "Em cima, à direita" },
            new[] { "BL", "Embaixo, à esquerda" },
            new[] { "BC", "Embaixo, no meio" },
            new[] { "BR", "Embaixo, à direita" },
        };

        MenuItem Check(string header, bool value, Action<bool> onChange)
        {
            var m = new MenuItem { Header = header, IsCheckable = true, IsChecked = value };
            m.Click += (s, e) => { onChange(m.IsChecked); cfg.Save(); };
            return m;
        }

        ContextMenu BuildMenu()
        {
            var m = new ContextMenu();
            anchorMenu = new MenuItem { Header = "Posição na tela" };
            foreach (var a in Anchors)
            {
                var key = a[0];
                var item = new MenuItem { Header = a[1], IsCheckable = true, Tag = key };
                item.Click += (s, e) =>
                {
                    cfg.Anchor = key;
                    cfg.Save();
                    RefreshAnchorMenu();
                    ApplyAnchor();
                };
                anchorMenu.Items.Add(item);
            }
            RefreshAnchorMenu();
            m.Items.Add(anchorMenu);
            m.Items.Add(Check("Sempre por cima", cfg.Topmost, v => { cfg.Topmost = v; Topmost = v; }));
            m.Items.Add(Check("Modo compacto", cfg.Compact, v => { cfg.Compact = v; ApplyCompact(); }));
            m.Items.Add(Check("Mostrar volume", cfg.ShowVolume, v => { cfg.ShowVolume = v; ApplyCompact(); }));
            m.Items.Add(Check("Aba de bloquear e rolar vídeos", cfg.ShowTab, v => { cfg.ShowTab = v; RenderPanel(); }));
            m.Items.Add(Check("Botões de navegação do celular na aba", cfg.ShowNav, v => { cfg.ShowNav = v; RenderPanel(); }));
            m.Items.Add(Check("Fundo com a cor do álbum", cfg.AlbumColor, v => { cfg.AlbumColor = v; ApplyAlbumColor(); }));
            m.Items.Add(new Separator());
            m.Items.Add(Check("Avisar ao trocar de música", cfg.Notify, v => cfg.Notify = v));
            m.Items.Add(Check("Atalhos: Ctrl+Alt + Espaço, ← →, ↑ ↓, PgUp/PgDn", cfg.Hotkeys, v => { cfg.Hotkeys = v; SetHotkeys(v); }));
            MenuItem mk = null;
            mk = Check("Teclas de mídia do teclado controlam o celular", cfg.MediaKeys, v =>
            {
                cfg.MediaKeys = v;
                if (!SetMediaKeys(v) && v)
                {
                    MessageBox.Show(this, "Outro programa já usa as teclas de mídia, então nem todas puderam ser usadas pelo dock.",
                        "Capsula Dock", MessageBoxButton.OK, MessageBoxImage.Information);
                }
            });
            m.Items.Add(mk);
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
            return m;
        }

        void RefreshAnchorMenu()
        {
            if (anchorMenu == null) return;
            foreach (var o in anchorMenu.Items)
            {
                var i = o as MenuItem;
                if (i != null) i.IsChecked = (string)i.Tag == cfg.Anchor;
            }
        }

        void SetupTray()
        {
            tray = new System.Windows.Forms.NotifyIcon { Text = "Capsula Dock", Visible = true };
            try { tray.Icon = System.Drawing.Icon.ExtractAssociatedIcon(System.Reflection.Assembly.GetExecutingAssembly().Location); }
            catch { tray.Icon = System.Drawing.SystemIcons.Application; }
            var menu = new System.Windows.Forms.ContextMenuStrip();
            menu.Items.Add("Mostrar / esconder", null, (s, e) => ToggleVisible());
            menu.Items.Add("Conectar a outro celular…", null, (s, e) => { Show(); ShowPair(); });
            menu.Items.Add("Sair", null, (s, e) => Quit());
            tray.ContextMenuStrip = menu;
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

        /// <summary>Encosta o dock no canto/meio escolhido da tela em que ele está (acima da barra de tarefas).</summary>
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
            Left = hz == 'L' ? tl.X : hz == 'C' ? (tl.X + br.X - w) / 2 : br.X - w;
            Top = v == 'T' ? tl.Y : br.Y - h;
        }

        void ApplyCompact()
        {
            info.Visibility = cfg.Compact ? Visibility.Collapsed : Visibility.Visible;
            progress.Visibility = cfg.Compact ? Visibility.Collapsed : Visibility.Visible;
            // no compacto o volume e o painel continuam, só com ícones (sem os nomes)
            volumeRow.Visibility = cfg.ShowVolume ? Visibility.Visible : Visibility.Collapsed;
            panel.Visibility = cfg.ShowControls ? Visibility.Visible : Visibility.Collapsed;
            foreach (var t in panelTiles)
                ((StackPanel)t.Child).Children[1].Visibility = cfg.Compact ? Visibility.Collapsed : Visibility.Visible;
            for (int i = 0; i < 3; i++)
                ((TextBlock)noiseSegs[i].Child).Text = cfg.Compact ? NoiseShort[i] : NoiseLong[i];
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
            tab.Visibility = Visibility.Collapsed;
            player.Visibility = Visibility.Collapsed;
            pair.Visibility = Visibility.Visible;
            hostBox.Text = cfg.Host;
            codeBox.Text = "";
            pairStatus.Text = message ?? "Na Cápsula, abra Controle pelo PC e ligue a opção. O celular e o PC precisam estar no mesmo Wi-Fi.";
            if (string.IsNullOrEmpty(cfg.Host)) Discover();
            codeBox.Focus();
        }

        // ---------- atalhos de teclado (funcionam com qualquer programa aberto) ----------

        [DllImport("user32.dll")] static extern bool RegisterHotKey(IntPtr hWnd, int id, uint mods, uint vk);
        [DllImport("user32.dll")] static extern bool UnregisterHotKey(IntPtr hWnd, int id);
        const uint ModAlt = 0x1, ModCtrl = 0x2, ModNoRepeat = 0x4000;
        // id, tecla virtual, comando
        static readonly int[] HotIds = { 1, 2, 3, 4, 5, 6, 7 };
        // espaço, →, ←, ↑, ↓, Page Down, Page Up
        static readonly uint[] HotVks = { 0x20, 0x27, 0x25, 0x26, 0x28, 0x22, 0x21 };
        static readonly string[] HotCmds = { "toggle", "next", "prev", "volup", "voldown", "scrollNext", "scrollPrev" };

        // teclas de mídia do teclado (sem modificador): play/pause, próxima, anterior
        static readonly int[] MediaIds = { 21, 22, 23 };
        static readonly uint[] MediaVks = { 0xB3, 0xB0, 0xB1 };
        static readonly string[] MediaCmds = { "toggle", "next", "prev" };

        /// <summary>Liga/desliga as teclas de mídia. Retorna false se outro programa já as usa.</summary>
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
            if (msg == 0x0312) // WM_HOTKEY
            {
                var i = Array.IndexOf(HotIds, wParam.ToInt32());
                if (i >= 0)
                {
                    if (HotCmds[i] == "toggle") TogglePlay(); else Cmd(HotCmds[i]);
                    handled = true;
                }
                var j = Array.IndexOf(MediaIds, wParam.ToInt32());
                if (j >= 0)
                {
                    if (MediaCmds[j] == "toggle") TogglePlay(); else Cmd(MediaCmds[j]);
                    handled = true;
                }
            }
            return IntPtr.Zero;
        }

        // ---------- atualização ----------

        /// <summary>Confere sozinho ao abrir e a cada 6 horas (se ligado).</summary>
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

        /// <summary>Botão "Verificar agora": sempre responde (tem versão nova, já está atualizado ou sem internet).</summary>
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

        /// <summary>Mostra a versão nova no menu; se o pedido foi manual, pergunta na hora.</summary>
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
            cts.Cancel(); // recomeça a escuta já com os novos dados
        }

        // ---------- comunicação ----------

        void Cmd(string c, long? ms = null)
        {
            if (cfg.Paired) Link.Command(cfg, c, ms);
        }

        void TogglePlay()
        {
            Cmd("toggle");
            if (state == null) return;
            // resposta imediata; o celular confirma em seguida
            state.Pos = state.PosNow;
            state.ReceivedAt = DateTime.UtcNow;
            state.Playing = !state.Playing;
            Render();
        }

        void SetVolumeFrom(double x, bool final)
        {
            var st = state;
            if (st == null || st.Vol < 0 || volumeBar.ActualWidth <= 0) return;
            var v = (int)Math.Round(Math.Max(0, Math.Min(1, x / volumeBar.ActualWidth)) * st.VolMax);
            var changed = v != volumeLocal;
            volumeLocal = v;
            RenderVolume();
            // não inunda o celular enquanto arrasta
            if (final || (changed && (DateTime.UtcNow - volumeSentAt).TotalMilliseconds > 120))
            {
                volumeSentAt = DateTime.UtcNow;
                Cmd("vol", v);
            }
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
                    if (!draggingVolume) volumeLocal = -1;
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
                    title.Text = "Sem conexão com o celular";
                    subtitle.Text = "Confira o Wi-Fi e a Cápsula. Tentando de novo…";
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

        async void LoadArt(long v)
        {
            artVersion = v;
            if (v == 0)
            {
                art.Background = Faint;
                art.Child = artGlyph;
                albumTint = null;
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
                art.Background = new ImageBrush(img) { Stretch = Stretch.UniformToFill };
                art.Child = null;
                albumTint = MainColor(img);
                ApplyAlbumColor();
            }
            catch { }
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
            var t = st.Has ? st.Title + " — " + st.Artist : "Capsula Dock";
            if (tray != null) tray.Text = t.Length > 63 ? t.Substring(0, 63) : t;
            // aviso do Windows quando a música troca
            if (st.Has && !string.IsNullOrEmpty(st.Title))
            {
                if (cfg.Notify && lastTitle != null && lastTitle != st.Title)
                    tray?.ShowBalloonTip(3000, st.Title, string.IsNullOrEmpty(st.Artist) ? st.App : st.Artist, System.Windows.Forms.ToolTipIcon.None);
                lastTitle = st.Title;
            }
            RenderProgress();
            RenderVolume();
            RenderPanel();
        }

        void RenderPanel()
        {
            var st = state;
            if (st == null) return;
            SetTile(tileTorch, st.Torch);
            tileShot.Visibility = st.CanShot ? Visibility.Visible : Visibility.Collapsed;
            queueButton.Visibility = st.Has && st.QueueCount > 0 ? Visibility.Visible : Visibility.Collapsed;
            if (queuePopup.IsOpen && st.Qv != queueShownFor) { var _ = FillQueue(); }
            // aba: só com o que dá para usar agora
            var vis = st.CanScroll ? Visibility.Visible : Visibility.Collapsed;
            tabLock.Visibility = st.CanLock ? Visibility.Visible : Visibility.Collapsed;
            tabVideo.Visibility = vis;
            tabNav.Visibility = st.CanScroll && cfg.ShowNav ? Visibility.Visible : Visibility.Collapsed;
            tabSep.Visibility = st.CanLock && st.CanScroll ? Visibility.Visible : Visibility.Collapsed;
            tab.Visibility = cfg.ShowTab && pair.Visibility != Visibility.Visible && (st.CanLock || st.CanScroll)
                ? Visibility.Visible : Visibility.Collapsed;
            torchRow.Visibility = st.Torch && st.TorchMax > 1 ? Visibility.Visible : Visibility.Collapsed;
            torchBar.Set(st.TorchLevel / (double)st.TorchMax);
            brightRow.Visibility = st.Bright >= 0 ? Visibility.Visible : Visibility.Collapsed;
            if (st.Bright >= 0) brightBar.Set(st.Bright / 255.0);
            noiseRow.Visibility = st.Noise != -1 ? Visibility.Visible : Visibility.Collapsed;
            var modes = new[] { 0, 2, 1 };
            for (int i = 0; i < 3; i++)
            {
                var on = st.Noise == modes[i];
                noiseSegs[i].Background = on ? White : Brushes.Transparent;
                ((TextBlock)noiseSegs[i].Child).Foreground = on ? Brushes.Black : White;
            }
        }

        void RenderProgress()
        {
            var st = state;
            var w = progress.ActualWidth;
            if (st == null || !st.Has || st.Dur <= 0 || w <= 0) { progressFill.Width = 0; return; }
            progressFill.Width = Math.Max(0, Math.Min(w, w * st.PosNow / (double)st.Dur));
        }

        void RenderVolume()
        {
            var st = state;
            var w = volumeBar.ActualWidth;
            var v = volumeLocal >= 0 ? volumeLocal : st?.Vol ?? -1;
            if (st == null || v < 0 || w <= 0) { volumeFill.Width = 0; return; }
            volumeFill.Width = Math.Max(0, Math.Min(w, w * v / (double)st.VolMax));
            volGlyph.Text = v == 0 ? GMute : GVolume;
        }
    }
}
