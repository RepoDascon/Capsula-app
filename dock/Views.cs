using System;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Media;
using System.Windows.Media.Effects;
using System.Windows.Threading;

namespace CapsulaDock
{
    /// <summary>O que os layouts pedem ao dock.</summary>
    public interface IDock
    {
        Config Cfg { get; }
        Brush CardBrush { get; }
        void Cmd(string c, long? v = null);
        void TogglePlay();
        void ToggleQueue(FrameworkElement anchor);
        void Seek(double frac);
        void SetVolume(double frac);
        void SetBright(double frac);
        void SetTorchLevel(double frac);
        void SetNoise(int mode);
        void CycleNoise();
        /// <summary>A rodinha sobre este elemento rola os vídeos (e não muda o volume).</summary>
        void ScrollWheelOn(UIElement e);
        bool PopupBusy { get; }
    }

    /// <summary>Os cinco layouts do dock (A a E), todos com o mesmo conteúdo, arrumado de jeitos diferentes.</summary>
    public static class Views
    {
        public static readonly string[][] All =
        {
            new[] { "A", "Barra única" },
            new[] { "B", "Ilha que expande" },
            new[] { "C", "Widget vertical" },
            new[] { "D", "Barra com gaveta" },
            new[] { "E", "Faixa na lateral" },
        };

        public static readonly int[] NoiseModes = { 0, 2, 1 }; // desligado, ambiente, cancelar
        public static readonly string[] NoiseNames = { "Desligado", "Ambiente", "Cancelar ruído" };

        public static DockView Build(string layout, IDock d)
        {
            switch (layout)
            {
                case "B": return BuildIsland(d);
                case "C": return BuildWidget(d);
                case "D": return BuildDrawer(d);
                case "E": return BuildSide(d);
                default: return BuildBar(d);
            }
        }

        // ---------------------------------------------------------------- peças comuns

        static Border Card(IDock d, UIElement child, CornerRadius r, Thickness pad)
        {
            return new Border
            {
                CornerRadius = r, Background = d.CardBrush, BorderBrush = Ui.Line, BorderThickness = new Thickness(1),
                Padding = pad, Child = child,
            };
        }

        /// <summary>Margem transparente com a sombra, em volta de tudo.</summary>
        static Border Shadowed(UIElement content, Thickness margin)
        {
            return new Border
            {
                Margin = margin, Child = content,
                Effect = new DropShadowEffect { BlurRadius = 22, ShadowDepth = 3, Opacity = 0.45, Color = Colors.Black },
            };
        }

        static StackPanel MusicControls(IDock d, DockView v, double playSize, double side)
        {
            var sp = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center };
            sp.Children.Add(Ui.Icon(Ui.GPrev, side, false, () => d.Cmd("prev"), "Anterior (Ctrl+Alt+←)"));
            var play = Ui.Icon(Ui.GPlay, playSize, true, d.TogglePlay, "Tocar/pausar (Ctrl+Alt+Espaço)");
            play.Margin = new Thickness(6, 0, 6, 0);
            v.PlayGlyphs.Add((TextBlock)play.Child);
            sp.Children.Add(play);
            sp.Children.Add(Ui.Icon(Ui.GNext, side, false, () => d.Cmd("next"), "Próxima (Ctrl+Alt+→)"));
            return sp;
        }

        static Border QueueButton(IDock d, DockView v, double size, Func<FrameworkElement> anchor)
        {
            var q = Ui.Icon(Ui.GQueue, size, false, () => d.ToggleQueue(anchor()), "Próximas da fila");
            v.NeedQueue.Add(q);
            return q;
        }

        static SliderBar ProgressBar(IDock d, DockView v)
        {
            var bar = new SliderBar(Ui.Faint, Ui.White) { Changed = (f, fin) => { if (fin) d.Seek(f); } };
            v.Progress.Add(bar);
            return bar;
        }

        /// <summary>Linha "1:12 ━━━━━━ 3:24".</summary>
        static Grid TimedProgress(IDock d, DockView v)
        {
            var g = new Grid();
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            var now = Ui.Text("0:00", 11, Ui.Dim);
            var total = Ui.Text("0:00", 11, Ui.Dim);
            v.TimeNow.Add(now);
            v.TimeTotal.Add(total);
            var bar = ProgressBar(d, v);
            bar.Root.Margin = new Thickness(8, 0, 8, 0);
            Grid.SetColumn(bar.Root, 1);
            Grid.SetColumn(total, 2);
            g.Children.Add(now);
            g.Children.Add(bar.Root);
            g.Children.Add(total);
            return g;
        }

        static Grid VolumeRow(IDock d, DockView v, Thickness margin)
        {
            var bar = new SliderBar(Ui.Faint, Ui.White) { Changed = (f, fin) => d.SetVolume(f) };
            v.Volumes.Add(bar);
            return Ui.SliderRow(Ui.GVolume, bar, margin);
        }

        static Border NoiseSegment(IDock d, DockView v, bool shortNames)
        {
            Border[] segs;
            var names = shortNames ? new[] { "Off", "Amb.", "ANC" } : NoiseNames;
            var seg = Ui.Segmented(names, i => d.SetNoise(NoiseModes[i]), out segs, 11.5);
            seg.Margin = new Thickness(3, 8, 3, 0);
            seg.ToolTip = "Modo de ruído dos Galaxy Buds";
            v.NoiseSegs.Add(segs);
            v.NeedNoise.Add(seg);
            return seg;
        }

        /// <summary>Lanterna, captura, brilho, intensidade da lanterna e ruído (o "⋯" da Cápsula).</summary>
        static StackPanel ControlsBlock(IDock d, DockView v, double width, bool withVolume, bool labels)
        {
            var sp = new StackPanel { Width = width };
            var tiles = Ui.TileGrid(width, labels ? 4 : 6);
            var torch = labels ? Ui.Tile(Ui.GLight, "Lanterna", () => d.Cmd("torch")) : Ui.IconTile(Ui.GLight, () => d.Cmd("torch"), "Lanterna");
            v.TorchTiles.Add(torch);
            tiles.Children.Add(torch);
            var shot = labels ? Ui.Tile(Ui.GShot, "Captura", () => d.Cmd("shot")) : Ui.IconTile(Ui.GShot, () => d.Cmd("shot"), "Captura de tela");
            v.NeedShot.Add(shot);
            tiles.Children.Add(shot);
            sp.Children.Add(tiles);
            if (withVolume) sp.Children.Add(VolumeRow(d, v, new Thickness(6, 8, 6, 0)));
            var tl = new SliderBar(Ui.Faint, Ui.White) { Changed = (f, fin) => d.SetTorchLevel(f) };
            v.TorchLevels.Add(tl);
            var tlRow = Ui.SliderRow(Ui.GLight, tl, new Thickness(6, 8, 6, 0));
            v.NeedTorchLevel.Add(tlRow);
            sp.Children.Add(tlRow);
            var br = new SliderBar(Ui.Faint, Ui.White) { Changed = (f, fin) => d.SetBright(f) };
            v.Brights.Add(br);
            var brRow = Ui.SliderRow(Ui.GBright, br, new Thickness(6, 8, 6, 0));
            v.NeedBright.Add(brRow);
            sp.Children.Add(brRow);
            sp.Children.Add(NoiseSegment(d, v, false));
            return sp;
        }

        /// <summary>Anterior, próximo, pausar, curtir, −10, +10 (rolar vídeos no app aberto).</summary>
        static StackPanel VideoBlock(IDock d, DockView v, double width, int cols, bool labels)
        {
            var sp = new StackPanel { Width = width };
            var g = Ui.TileGrid(width, cols);
            Func<string, string, Action, bool, Border> t = (glyph, label, a, txt) =>
                labels ? Ui.Tile(glyph, label, a, txt) : Ui.IconTile(glyph, a, label, 42, txt);
            g.Children.Add(t(Ui.GUp, "Anterior", () => d.Cmd("scrollPrev"), false));
            g.Children.Add(t(Ui.GDown, "Próximo", () => d.Cmd("scrollNext"), false));
            g.Children.Add(t(Ui.GPause, "Pausar", () => d.Cmd("scrollTap"), false));
            g.Children.Add(t(Ui.GHeart, "Curtir", () => d.Cmd("like"), false));
            g.Children.Add(t("−10", "Voltar 10 s", () => d.Cmd("seekBack"), true));
            g.Children.Add(t("+10", "Avançar 10 s", () => d.Cmd("seekFwd"), true));
            v.NeedScroll.Add(g);
            d.ScrollWheelOn(g);
            sp.Children.Add(g);
            sp.Children.Add(NeedsAccessibility(v));
            return sp;
        }

        /// <summary>Voltar, início, recentes, notificações, ajustes rápidos, bloquear.</summary>
        static WrapPanel PhoneBlock(IDock d, DockView v, double width, int cols, bool labels)
        {
            var g = Ui.TileGrid(width, cols);
            Func<string, string, Action, Border> t = (glyph, label, a) => labels ? Ui.Tile(glyph, label, a) : Ui.IconTile(glyph, a, label);
            foreach (var b in new[]
            {
                t(Ui.GBack, "Voltar", () => d.Cmd("navBack")),
                t(Ui.GHome, "Início", () => d.Cmd("navHome")),
                t(Ui.GRecents, "Recentes", () => d.Cmd("navRecents")),
                t(Ui.GNotifs, "Avisos", () => d.Cmd("navNotifs")),
                t(Ui.GQuick, "Ajustes", () => d.Cmd("navQuick")),
            })
            {
                v.NeedScroll.Add(b);
                g.Children.Add(b);
            }
            var lk = t(Ui.GLock, "Bloquear", () => d.Cmd("lock"));
            v.NeedLock.Add(lk);
            g.Children.Add(lk);
            return g;
        }

        static TextBlock NeedsAccessibility(DockView v)
        {
            var tb = Ui.Text("Rolar vídeos e navegar precisam da Cápsula no modo Acessibilidade.", 11.5, Ui.Soft);
            tb.TextWrapping = TextWrapping.Wrap;
            tb.TextTrimming = TextTrimming.None;
            tb.Margin = new Thickness(6, 6, 6, 4);
            v.NoScroll.Add(tb);
            return tb;
        }

        static StackPanel TitleBlock(DockView v, double titleSize = 15)
        {
            var sp = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
            var t = Ui.Text("Capsula", titleSize, Ui.White, true);
            var s = Ui.Text("Conectando…", 12, Ui.Soft);
            s.Margin = new Thickness(0, 2, 0, 0);
            v.Titles.Add(t);
            v.Subtitles.Add(s);
            sp.Children.Add(t);
            sp.Children.Add(s);
            return sp;
        }

        // ---------------------------------------------------------------- A · Barra única

        static DockView BuildBar(IDock d)
        {
            var v = new DockView();
            var compact = d.Cfg.Compact;
            var col = new StackPanel();

            // linha 1: capa, nome e progresso, controles, fila e volume
            var row1 = new Grid { Margin = new Thickness(14, 14, 14, 10) };
            foreach (var w in new[] { GridLength.Auto, new GridLength(1, GridUnitType.Star), GridLength.Auto, GridLength.Auto, GridLength.Auto })
                row1.ColumnDefinitions.Add(new ColumnDefinition { Width = w });
            var art = v.AddArt(Ui.Art(compact ? 44 : 60, compact ? 44 : 60, 14));
            row1.Children.Add(art);
            var info = TitleBlock(v);
            info.Margin = new Thickness(14, 0, 10, 0);
            info.Width = 250;
            var tp = TimedProgress(d, v);
            tp.Margin = new Thickness(0, 9, 0, 0);
            info.Children.Add(tp);
            if (compact) info.Visibility = Visibility.Collapsed;
            Grid.SetColumn(info, 1);
            row1.Children.Add(info);
            var ctl = MusicControls(d, v, 46, 36);
            ctl.Margin = new Thickness(compact ? 10 : 0, 0, 0, 0);
            Grid.SetColumn(ctl, 2);
            row1.Children.Add(ctl);
            var sep = Ui.Sep(true);
            Grid.SetColumn(sep, 3);
            row1.Children.Add(sep);
            var side = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
            side.Children.Add(QueueButton(d, v, 30, () => v.Anchor));
            Grid volRow = null;
            var volBtn = Ui.Icon(Ui.GVolume, 30, false, () =>
            {
                d.Cfg.ShowVolume = !d.Cfg.ShowVolume;
                d.Cfg.Save();
                volRow.Visibility = d.Cfg.ShowVolume ? Visibility.Visible : Visibility.Collapsed;
            }, "Volume do celular");
            side.Children.Add(volBtn);
            Grid.SetColumn(side, 4);
            row1.Children.Add(side);
            col.Children.Add(row1);

            volRow = VolumeRow(d, v, new Thickness(16, 0, 18, 8));
            volRow.Visibility = d.Cfg.ShowVolume ? Visibility.Visible : Visibility.Collapsed;
            col.Children.Add(volRow);

            // linha 2: vídeos e celular
            var row2 = new DockPanel { Margin = new Thickness(10, 0, 10, 8), LastChildFill = false };
            var top = new Border { Height = 1, Background = Ui.Line, Margin = new Thickness(0, 0, 0, 8) };
            DockPanel.SetDock(top, Dock.Top);
            row2.Children.Add(top);
            StackPanel extras = null;
            var more = Ui.Icon(Ui.GMore, 30, false, () =>
            {
                d.Cfg.ShowControls = !d.Cfg.ShowControls;
                d.Cfg.Save();
                extras.Visibility = d.Cfg.ShowControls ? Visibility.Visible : Visibility.Collapsed;
            }, "Lanterna, brilho, ruído…");
            DockPanel.SetDock(more, Dock.Right);
            row2.Children.Add(more);
            var line = new StackPanel { Orientation = Orientation.Horizontal };
            var videos = new StackPanel { Orientation = Orientation.Horizontal };
            if (!compact) videos.Children.Add(Label("Vídeos"));
            videos.Children.Add(Ui.Icon(Ui.GUp, 30, false, () => d.Cmd("scrollPrev"), "Vídeo anterior (rodinha para cima)"));
            videos.Children.Add(Ui.Icon(Ui.GDown, 30, false, () => d.Cmd("scrollNext"), "Próximo vídeo (rodinha para baixo)"));
            videos.Children.Add(Ui.Icon(Ui.GHeart, 30, false, () => d.Cmd("like"), "Curtir"));
            videos.Children.Add(Ui.TextIcon("−10", 34, () => d.Cmd("seekBack"), "Voltar 10 s"));
            videos.Children.Add(Ui.TextIcon("+10", 34, () => d.Cmd("seekFwd"), "Avançar 10 s"));
            videos.Children.Add(Ui.Sep(true));
            v.NeedScroll.Add(videos);
            d.ScrollWheelOn(videos);
            line.Children.Add(videos);
            var phone = new StackPanel { Orientation = Orientation.Horizontal };
            if (!compact) phone.Children.Add(Label("Celular"));
            phone.Children.Add(Ui.Icon(Ui.GBack, 30, false, () => d.Cmd("navBack"), "Voltar"));
            phone.Children.Add(Ui.Icon(Ui.GHome, 30, false, () => d.Cmd("navHome"), "Início"));
            phone.Children.Add(Ui.Icon(Ui.GRecents, 30, false, () => d.Cmd("navRecents"), "Recentes"));
            v.NeedScroll.Add(phone);
            line.Children.Add(phone);
            var lk = Ui.Icon(Ui.GLock, 30, false, () => d.Cmd("lock"), "Bloquear a tela");
            v.NeedLock.Add(lk);
            line.Children.Add(lk);
            row2.Children.Add(line);
            col.Children.Add(row2);

            // linha 3 (⋯): lanterna, captura, avisos, ajustes, brilho, ruído
            extras = new StackPanel { Margin = new Thickness(10, 0, 10, 10) };
            var ex = Ui.TileGrid(compact ? 260 : 560, compact ? 4 : 8);
            var torch = Ui.IconTile(Ui.GLight, () => d.Cmd("torch"), "Lanterna", 38);
            v.TorchTiles.Add(torch);
            ex.Children.Add(torch);
            var shot = Ui.IconTile(Ui.GShot, () => d.Cmd("shot"), "Captura de tela", 38);
            v.NeedShot.Add(shot);
            ex.Children.Add(shot);
            var nt = Ui.IconTile(Ui.GNotifs, () => d.Cmd("navNotifs"), "Notificações", 38);
            var qs = Ui.IconTile(Ui.GQuick, () => d.Cmd("navQuick"), "Configurações rápidas", 38);
            v.NeedScroll.Add(nt);
            v.NeedScroll.Add(qs);
            ex.Children.Add(nt);
            ex.Children.Add(qs);
            extras.Children.Add(ex);
            var tl = new SliderBar(Ui.Faint, Ui.White) { Changed = (f, fin) => d.SetTorchLevel(f) };
            v.TorchLevels.Add(tl);
            var tlRow = Ui.SliderRow(Ui.GLight, tl, new Thickness(6, 6, 8, 0));
            v.NeedTorchLevel.Add(tlRow);
            extras.Children.Add(tlRow);
            var br = new SliderBar(Ui.Faint, Ui.White) { Changed = (f, fin) => d.SetBright(f) };
            v.Brights.Add(br);
            var brRow = Ui.SliderRow(Ui.GBright, br, new Thickness(6, 6, 8, 0));
            v.NeedBright.Add(brRow);
            extras.Children.Add(brRow);
            extras.Children.Add(NoiseSegment(d, v, compact));
            extras.Visibility = d.Cfg.ShowControls ? Visibility.Visible : Visibility.Collapsed;
            col.Children.Add(extras);

            var card = Card(d, col, new CornerRadius(20), new Thickness(0));
            v.Anchor = card;
            v.Root = Shadowed(card, new Thickness(14));
            return v;
        }

        static TextBlock Label(string s)
        {
            var t = Ui.Text(s, 11, Ui.Dim, true);
            t.VerticalAlignment = VerticalAlignment.Center;
            t.Margin = new Thickness(4, 0, 4, 0);
            return t;
        }

        // ---------------------------------------------------------------- B · Ilha que expande

        static DockView BuildIsland(IDock d)
        {
            var v = new DockView();
            var host = new Grid();

            // parada: uma pílula
            var pill = new Grid { Height = 46, Width = 300 };
            pill.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            pill.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            pill.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            var smallArt = v.AddArt(Ui.Art(32, 32, 16));
            smallArt.Margin = new Thickness(7, 0, 0, 0);
            pill.Children.Add(smallArt);
            var combined = Ui.Text("Capsula", 13, Ui.White, true);
            combined.VerticalAlignment = VerticalAlignment.Center;
            combined.Margin = new Thickness(10, 0, 8, 0);
            v.Combined.Add(combined);
            Grid.SetColumn(combined, 1);
            pill.Children.Add(combined);
            var play = Ui.Icon(Ui.GPlay, 34, true, d.TogglePlay, "Tocar/pausar");
            play.Margin = new Thickness(0, 0, 6, 0);
            v.PlayGlyphs.Add((TextBlock)play.Child);
            Grid.SetColumn(play, 2);
            pill.Children.Add(play);
            var pillCard = Card(d, pill, new CornerRadius(23), new Thickness(0));

            // aberta: cartão com abas
            const double W = 360;
            var col = new StackPanel { Width = W - 30 };
            var head = new Grid();
            head.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            head.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            head.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            head.Children.Add(v.AddArt(Ui.Art(54, 54, 14)));
            var tb = TitleBlock(v);
            tb.Margin = new Thickness(12, 0, 6, 0);
            Grid.SetColumn(tb, 1);
            head.Children.Add(tb);
            var q = QueueButton(d, v, 34, () => v.Anchor);
            Grid.SetColumn(q, 2);
            head.Children.Add(q);
            col.Children.Add(head);
            var pr = ProgressBar(d, v);
            pr.Root.Margin = new Thickness(2, 10, 2, 4);
            col.Children.Add(pr.Root);
            var ctl = MusicControls(d, v, 46, 36);
            ctl.HorizontalAlignment = HorizontalAlignment.Center;
            col.Children.Add(ctl);

            var pages = new Grid { Margin = new Thickness(0, 10, 0, 0) };
            var music = new StackPanel();
            music.Children.Add(VolumeRow(d, v, new Thickness(6, 4, 6, 2)));
            music.Children.Add(NoiseSegment(d, v, false));
            var videos = VideoBlock(d, v, W - 30, 6, true);
            var phone = new StackPanel();
            phone.Children.Add(PhoneBlock(d, v, W - 30, 6, true));
            phone.Children.Add(ControlsBlock(d, v, W - 30, false, false));
            var panels = new UIElement[] { music, videos, phone };
            foreach (var p in panels) pages.Children.Add(p);
            Border[] segs = null;
            Action<int> show = i =>
            {
                for (int k = 0; k < panels.Length; k++) panels[k].Visibility = k == i ? Visibility.Visible : Visibility.Collapsed;
                Ui.MarkSeg(segs, i);
            };
            var tabs = Ui.Segmented(new[] { "Música", "Vídeos", "Celular" }, i => show(i), out segs);
            tabs.Margin = new Thickness(0, 12, 0, 0);
            col.Children.Add(tabs);
            col.Children.Add(pages);
            show(1);
            var big = Card(d, col, new CornerRadius(26), new Thickness(14));
            big.Visibility = Visibility.Collapsed;

            host.Children.Add(pillCard);
            host.Children.Add(big);
            v.Anchor = big;
            // abre ao passar o mouse; fecha um pouco depois de sair
            var closeTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(650) };
            closeTimer.Tick += (s, e) =>
            {
                closeTimer.Stop();
                if (d.PopupBusy) { closeTimer.Start(); return; }
                big.Visibility = Visibility.Collapsed;
                pillCard.Visibility = Visibility.Visible;
            };
            v.Hover = inside =>
            {
                if (inside)
                {
                    closeTimer.Stop();
                    pillCard.Visibility = Visibility.Collapsed;
                    big.Visibility = Visibility.Visible;
                }
                else closeTimer.Start();
            };
            v.Root = Shadowed(host, new Thickness(14));
            return v;
        }

        // ---------------------------------------------------------------- C · Widget vertical

        static DockView BuildWidget(IDock d)
        {
            var v = new DockView();
            const double W = 272;
            var col = new StackPanel { Width = W };
            col.Children.Add(v.AddArt(Ui.Art(W, 132, 16)));
            var head = new Grid { Margin = new Thickness(0, 10, 0, 0) };
            head.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            head.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            head.Children.Add(TitleBlock(v));
            var q = QueueButton(d, v, 34, () => v.Anchor);
            Grid.SetColumn(q, 1);
            head.Children.Add(q);
            col.Children.Add(head);
            var tp = TimedProgress(d, v);
            tp.Margin = new Thickness(0, 8, 0, 2);
            col.Children.Add(tp);
            var ctl = MusicControls(d, v, 44, 36);
            ctl.HorizontalAlignment = HorizontalAlignment.Center;
            ctl.Margin = new Thickness(0, 2, 0, 2);
            col.Children.Add(ctl);
            col.Children.Add(VolumeRow(d, v, new Thickness(2, 4, 2, 6)));

            // grade fixa de atalhos (ícones, com dica ao passar o mouse)
            var g = Ui.TileGrid(W, 4);
            Func<string, string, string, bool, Border> t = (glyph, tip, cmd, txt) => Ui.IconTile(glyph, () => d.Cmd(cmd), tip, 42, txt);
            foreach (var b in new[]
            {
                t(Ui.GUp, "Vídeo anterior", "scrollPrev", false),
                t(Ui.GDown, "Próximo vídeo", "scrollNext", false),
                t(Ui.GHeart, "Curtir", "like", false),
                t(Ui.GPause, "Pausar vídeo", "scrollTap", false),
                t("−10", "Voltar 10 s", "seekBack", true),
                t("+10", "Avançar 10 s", "seekFwd", true),
            })
            {
                v.NeedScroll.Add(b);
                d.ScrollWheelOn(b);
                g.Children.Add(b);
            }
            var torch = Ui.IconTile(Ui.GLight, () => d.Cmd("torch"), "Lanterna");
            v.TorchTiles.Add(torch);
            g.Children.Add(torch);
            var noiseTile = Ui.IconTile(Ui.GHeadphones, d.CycleNoise, "Modo de ruído (clique para trocar)");
            v.NoiseLabels.Add((TextBlock)noiseTile.Child);
            v.NeedNoise.Add(noiseTile);
            g.Children.Add(noiseTile);
            foreach (var b in new[]
            {
                t(Ui.GBack, "Voltar", "navBack", false),
                t(Ui.GHome, "Início", "navHome", false),
                t(Ui.GNotifs, "Notificações", "navNotifs", false),
            })
            {
                v.NeedScroll.Add(b);
                g.Children.Add(b);
            }
            var lk = t(Ui.GLock, "Bloquear a tela", "lock", false);
            v.NeedLock.Add(lk);
            g.Children.Add(lk);
            var shot = t(Ui.GShot, "Captura de tela", "shot", false);
            v.NeedShot.Add(shot);
            g.Children.Add(shot);
            col.Children.Add(g);
            var br = new SliderBar(Ui.Faint, Ui.White) { Changed = (f, fin) => d.SetBright(f) };
            v.Brights.Add(br);
            var brRow = Ui.SliderRow(Ui.GBright, br, new Thickness(2, 8, 2, 0));
            v.NeedBright.Add(brRow);
            col.Children.Add(brRow);

            var card = Card(d, col, new CornerRadius(24), new Thickness(14));
            v.Anchor = card;
            v.Root = Shadowed(card, new Thickness(14));
            return v;
        }

        // ---------------------------------------------------------------- D · Barra com gaveta

        static DockView BuildDrawer(IDock d)
        {
            var v = new DockView();
            const double W = 470;
            var stack = new StackPanel { Width = W };

            // barra
            var bar = new Grid();
            foreach (var w in new[] { GridLength.Auto, new GridLength(1, GridUnitType.Star), GridLength.Auto, GridLength.Auto })
                bar.ColumnDefinitions.Add(new ColumnDefinition { Width = w });
            bar.Children.Add(v.AddArt(Ui.Art(44, 44, 12)));
            var info = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(12, 0, 8, 0) };
            var t = Ui.Text("Capsula", 14, Ui.White, true);
            v.Titles.Add(t);
            info.Children.Add(t);
            var pr = ProgressBar(d, v);
            pr.Root.Margin = new Thickness(0, 4, 0, 0);
            info.Children.Add(pr.Root);
            Grid.SetColumn(info, 1);
            bar.Children.Add(info);
            var ctl = MusicControls(d, v, 42, 34);
            Grid.SetColumn(ctl, 2);
            bar.Children.Add(ctl);
            Border toggle = null;
            Border barCard = null, drawerCard = null;
            bool open = d.Cfg.ShowControls, bottom = true;
            Action layout = null;
            toggle = Ui.Icon(Ui.GChevUp, 34, false, () =>
            {
                open = !open;
                d.Cfg.ShowControls = open;
                d.Cfg.Save();
                layout();
            }, "Abrir/fechar a gaveta");
            toggle.Margin = new Thickness(6, 0, 0, 0);
            toggle.Background = Ui.Faint;
            Grid.SetColumn(toggle, 3);
            bar.Children.Add(toggle);
            barCard = Card(d, bar, new CornerRadius(22), new Thickness(10, 10, 10, 10));

            // gaveta com abas
            var dcol = new StackPanel();
            var pages = new Grid { Margin = new Thickness(0, 10, 0, 0) };
            var videos = VideoBlock(d, v, W - 26, 6, true);
            var phone = PhoneBlock(d, v, W - 26, 6, true);
            var ctrls = ControlsBlock(d, v, W - 26, true, true);
            var qb = Ui.Tile(Ui.GQueue, "Fila", () => d.ToggleQueue(v.Anchor));
            v.NeedQueue.Add(qb);
            ((WrapPanel)ctrls.Children[0]).Children.Add(qb);
            var panels = new UIElement[] { videos, phone, ctrls };
            foreach (var p in panels) pages.Children.Add(p);
            Border[] segs = null;
            Action<int> show = i =>
            {
                for (int k = 0; k < panels.Length; k++) panels[k].Visibility = k == i ? Visibility.Visible : Visibility.Collapsed;
                Ui.MarkSeg(segs, i);
            };
            var tabs = Ui.Segmented(new[] { "Vídeos", "Celular", "Controles" }, i => show(i), out segs);
            dcol.Children.Add(tabs);
            dcol.Children.Add(pages);
            show(0);
            drawerCard = Card(d, dcol, new CornerRadius(22), new Thickness(12, 12, 12, 10));

            // a gaveta abre para o lado com espaço e fica colada na barra
            layout = () =>
            {
                stack.Children.Clear();
                drawerCard.Visibility = open ? Visibility.Visible : Visibility.Collapsed;
                ((TextBlock)toggle.Child).Text = (open == bottom) ? Ui.GChevDown : Ui.GChevUp;
                if (!open)
                {
                    barCard.CornerRadius = new CornerRadius(22);
                    barCard.BorderThickness = new Thickness(1);
                    stack.Children.Add(barCard);
                    return;
                }
                if (bottom)
                {
                    drawerCard.CornerRadius = new CornerRadius(22, 22, 0, 0);
                    drawerCard.BorderThickness = new Thickness(1, 1, 1, 0);
                    barCard.CornerRadius = new CornerRadius(0, 0, 22, 22);
                    barCard.BorderThickness = new Thickness(1, 1, 1, 1);
                    stack.Children.Add(drawerCard);
                    stack.Children.Add(barCard);
                }
                else
                {
                    barCard.CornerRadius = new CornerRadius(22, 22, 0, 0);
                    barCard.BorderThickness = new Thickness(1, 1, 1, 1);
                    drawerCard.CornerRadius = new CornerRadius(0, 0, 22, 22);
                    drawerCard.BorderThickness = new Thickness(1, 0, 1, 1);
                    stack.Children.Add(barCard);
                    stack.Children.Add(drawerCard);
                }
            };
            v.PlacedInBottomHalf = b => { if (b != bottom) { bottom = b; layout(); } };
            v.Deactivated = () => { if (open && !d.PopupBusy) { open = false; layout(); } };
            layout();
            v.Anchor = stack;
            v.Root = Shadowed(stack, new Thickness(14));
            return v;
        }

        // ---------------------------------------------------------------- E · Faixa na lateral

        static DockView BuildSide(IDock d)
        {
            var v = new DockView();
            var anchor = d.Cfg.Anchor;
            var leftEdge = anchor == "ML";
            var rightEdge = anchor == "MR";
            var col = new StackPanel { Width = 56, Margin = new Thickness(0, 10, 0, 10) };
            var art = v.AddArt(Ui.Art(40, 40, 12));
            art.HorizontalAlignment = HorizontalAlignment.Center;
            art.Margin = new Thickness(0, 0, 0, 6);
            col.Children.Add(art);
            Action<UIElement> add = e => { ((FrameworkElement)e).HorizontalAlignment = HorizontalAlignment.Center; ((FrameworkElement)e).Margin = new Thickness(0, 1, 0, 1); col.Children.Add(e); };
            add(Ui.Icon(Ui.GPrev, 32, false, () => d.Cmd("prev"), "Anterior"));
            var play = Ui.Icon(Ui.GPlay, 38, true, d.TogglePlay, "Tocar/pausar");
            v.PlayGlyphs.Add((TextBlock)play.Child);
            add(play);
            add(Ui.Icon(Ui.GNext, 32, false, () => d.Cmd("next"), "Próxima"));
            var vids = new StackPanel();
            vids.Children.Add(Ui.Sep(false));
            foreach (var b in new[]
            {
                Ui.Icon(Ui.GUp, 32, false, () => d.Cmd("scrollPrev"), "Vídeo anterior (rodinha)"),
                Ui.Icon(Ui.GDown, 32, false, () => d.Cmd("scrollNext"), "Próximo vídeo (rodinha)"),
                Ui.Icon(Ui.GHeart, 32, false, () => d.Cmd("like"), "Curtir"),
                Ui.Icon(Ui.GHome, 32, false, () => d.Cmd("navHome"), "Início do celular"),
            })
            {
                b.HorizontalAlignment = HorizontalAlignment.Center;
                b.Margin = new Thickness(0, 1, 0, 1);
                vids.Children.Add(b);
            }
            v.NeedScroll.Add(vids);
            d.ScrollWheelOn(vids);
            col.Children.Add(vids);
            var lk = Ui.Icon(Ui.GLock, 32, false, () => d.Cmd("lock"), "Bloquear a tela");
            v.NeedLock.Add(lk);
            add(lk);

            // "⋯": todo o resto num balão
            var morePanel = new StackPanel { Width = 300 };
            morePanel.Children.Add(VideoBlock(d, v, 300, 6, false));
            morePanel.Children.Add(PhoneBlock(d, v, 300, 6, false));
            morePanel.Children.Add(ControlsBlock(d, v, 300, true, false));
            var morePopup = MakePopup(Card(d, morePanel, new CornerRadius(18), new Thickness(10)), false);
            v.Popups.Add(morePopup);
            add(Ui.Icon(Ui.GMore, 32, false, () => { morePopup.IsOpen = !morePopup.IsOpen; }, "Mais controles"));

            // balão com o nome e o progresso, ao passar o mouse na capa
            var info = TitleBlock(v, 14);
            info.Width = 220;
            var tp = TimedProgress(d, v);
            tp.Margin = new Thickness(0, 10, 0, 0);
            info.Children.Add(tp);
            info.Children.Add(VolumeRow(d, v, new Thickness(0, 8, 0, 0)));
            var q = QueueButton(d, v, 30, () => v.Anchor);
            q.HorizontalAlignment = HorizontalAlignment.Right;
            info.Children.Add(q);
            var infoPopup = MakePopup(Card(d, info, new CornerRadius(18), new Thickness(14, 12, 14, 8)), true);
            v.Popups.Add(infoPopup);
            var closeInfo = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(500) };
            closeInfo.Tick += (s, e) =>
            {
                if (art.IsMouseOver || ((FrameworkElement)infoPopup.Child).IsMouseOver) return;
                closeInfo.Stop();
                infoPopup.IsOpen = false;
            };
            art.MouseEnter += (s, e) => { infoPopup.IsOpen = true; closeInfo.Start(); };

            var radius = rightEdge ? new CornerRadius(18, 0, 0, 18) : leftEdge ? new CornerRadius(0, 18, 18, 0) : new CornerRadius(18);
            var card = Card(d, col, radius, new Thickness(0));
            if (rightEdge) card.BorderThickness = new Thickness(1, 1, 0, 1);
            if (leftEdge) card.BorderThickness = new Thickness(0, 1, 1, 1);
            v.Anchor = card;
            // a balão abre para o lado de dentro da tela
            var side = leftEdge ? PlacementMode.Right : PlacementMode.Left;
            foreach (var p in v.Popups) { p.PlacementTarget = card; p.Placement = side; p.HorizontalOffset = leftEdge ? 8 : -8; }
            v.PlacedInBottomHalf = _ => { };
            v.Root = Shadowed(card, new Thickness(leftEdge ? 0 : 14, 14, rightEdge ? 0 : 14, 14));
            return v;
        }

        static Popup MakePopup(UIElement child, bool staysOpen)
        {
            return new Popup { AllowsTransparency = true, StaysOpen = staysOpen, Child = child, PopupAnimation = PopupAnimation.Fade };
        }
    }
}
