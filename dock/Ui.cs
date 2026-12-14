using System;
using System.Collections.Generic;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;

namespace CapsulaDock
{
    /// <summary>Peças visuais usadas por todos os layouts.</summary>
    public static class Ui
    {
        // ícones da fonte Segoe MDL2 Assets (vem no Windows 10 e 11)
        public const string GPrev = "", GNext = "", GPlay = "", GPause = "", GMusic = "",
            GClose = "", GVolume = "", GMute = "", GMore = "", GLight = "",
            GShot = "", GLock = "", GBright = "", GUp = "", GDown = "",
            GQueue = "", GHeart = "", GBack = "", GHome = "", GRecents = "",
            GNotifs = "", GQuick = "", GHeadphones = "", GChevUp = "", GChevDown = "";

        public static readonly FontFamily Icons = new FontFamily("Segoe MDL2 Assets");
        public static readonly FontFamily Font = new FontFamily("Segoe UI Variable Text, Segoe UI");
        public static readonly Brush White = Brushes.White;
        public static readonly Brush Soft = new SolidColorBrush(Color.FromArgb(0xB3, 0xFF, 0xFF, 0xFF));
        public static readonly Brush Dim = new SolidColorBrush(Color.FromArgb(0x8C, 0xFF, 0xFF, 0xFF));
        public static readonly Brush Faint = new SolidColorBrush(Color.FromArgb(0x1F, 0xFF, 0xFF, 0xFF));
        public static readonly Brush Hover = new SolidColorBrush(Color.FromArgb(0x33, 0xFF, 0xFF, 0xFF));
        public static readonly Brush Line = new SolidColorBrush(Color.FromArgb(0x22, 0xFF, 0xFF, 0xFF));

        public static TextBlock Text(string s, double size, Brush fg, bool bold = false)
        {
            return new TextBlock
            {
                Text = s, FontSize = size, Foreground = fg, FontFamily = Font,
                FontWeight = bold ? FontWeights.SemiBold : FontWeights.Normal,
                TextTrimming = TextTrimming.CharacterEllipsis,
            };
        }

        static void Clickable(Border b, Action onClick, Brush normal, Brush hover)
        {
            b.Cursor = Cursors.Hand;
            b.MouseEnter += (s, e) => { if (b.Tag as string != "on") b.Background = hover; };
            b.MouseLeave += (s, e) => { if (b.Tag as string != "on") b.Background = normal; };
            b.MouseLeftButtonDown += (s, e) => e.Handled = true; // não arrasta a janela
            b.MouseLeftButtonUp += (s, e) => { e.Handled = true; onClick(); };
        }

        /// <summary>Botão redondo com ícone. primary = branco com ícone preto (o play).</summary>
        public static Border Icon(string glyph, double size, bool primary, Action onClick, string tip = null)
        {
            var tb = new TextBlock
            {
                Text = glyph, FontFamily = Icons, FontSize = Math.Round(size * 0.42),
                Foreground = primary ? Brushes.Black : White,
                HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center,
            };
            var normal = primary ? White : (Brush)Brushes.Transparent;
            var b = new Border { Width = size, Height = size, CornerRadius = new CornerRadius(size / 2), Background = normal, Child = tb, ToolTip = tip };
            Clickable(b, onClick, normal, primary ? new SolidColorBrush(Color.FromRgb(0xE6, 0xE6, 0xE6)) : Hover);
            return b;
        }

        /// <summary>Botão redondo com texto curto no lugar do ícone (ex.: "+10").</summary>
        public static Border TextIcon(string text, double size, Action onClick, string tip)
        {
            var b = Icon(text, size, false, onClick, tip);
            var tb = (TextBlock)b.Child;
            tb.FontFamily = Font;
            tb.FontSize = 11.5;
            tb.FontWeight = FontWeights.SemiBold;
            return b;
        }

        /// <summary>Bloco com ícone e nome embaixo (para grades).</summary>
        public static Border Tile(string glyph, string label, Action onClick, bool textGlyph = false)
        {
            var g = new TextBlock
            {
                Text = glyph, FontFamily = textGlyph ? Font : Icons, FontSize = textGlyph ? 13 : 16,
                FontWeight = textGlyph ? FontWeights.Bold : FontWeights.Normal,
                Foreground = White, HorizontalAlignment = HorizontalAlignment.Center,
            };
            var l = new TextBlock { Text = label, FontFamily = Font, FontSize = 10.5, Foreground = Soft, Margin = new Thickness(0, 4, 0, 0), HorizontalAlignment = HorizontalAlignment.Center, TextTrimming = TextTrimming.CharacterEllipsis };
            var sp = new StackPanel { HorizontalAlignment = HorizontalAlignment.Center };
            sp.Children.Add(g);
            sp.Children.Add(l);
            var b = new Border { CornerRadius = new CornerRadius(13), Background = Faint, Padding = new Thickness(2, 9, 2, 7), Margin = new Thickness(3), Child = sp };
            Clickable(b, onClick, Faint, Hover);
            return b;
        }

        /// <summary>Bloco só com ícone (grade compacta), com dica ao passar o mouse.</summary>
        public static Border IconTile(string glyph, Action onClick, string tip, double height = 42, bool textGlyph = false)
        {
            var g = new TextBlock
            {
                Text = glyph, FontFamily = textGlyph ? Font : Icons, FontSize = textGlyph ? 12.5 : 16,
                FontWeight = textGlyph ? FontWeights.Bold : FontWeights.Normal,
                Foreground = White, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center,
            };
            var b = new Border { CornerRadius = new CornerRadius(12), Background = Faint, Height = height, Margin = new Thickness(3), Child = g, ToolTip = tip };
            Clickable(b, onClick, Faint, Hover);
            return b;
        }

        /// <summary>Acende (fundo branco) ou apaga um bloco ou botão.</summary>
        public static void SetOn(Border b, bool on)
        {
            b.Tag = on ? "on" : null;
            b.Background = on ? White : Faint;
            foreach (var t in Texts(b.Child))
                t.Foreground = on ? Brushes.Black : (t.FontSize <= 11 ? Soft : White);
        }

        static IEnumerable<TextBlock> Texts(UIElement e)
        {
            if (e is TextBlock tb) { yield return tb; yield break; }
            if (e is Panel p)
                foreach (UIElement c in p.Children)
                    foreach (var t in Texts(c)) yield return t;
        }

        /// <summary>Grade que se reorganiza quando um bloco some (ex.: sem Acessibilidade).</summary>
        public static WrapPanel TileGrid(double width, int columns)
        {
            return new WrapPanel { Width = width, ItemWidth = Math.Floor(width / columns) };
        }

        public static Border Sep(bool vertical)
        {
            return vertical
                ? new Border { Width = 1, Margin = new Thickness(5, 6, 5, 6), Background = Line }
                : new Border { Height = 1, Margin = new Thickness(6, 5, 6, 5), Background = Line };
        }

        /// <summary>Capa do álbum (o desenho vem depois, com a imagem do celular).</summary>
        public static Border Art(double w, double h, double radius)
        {
            return new Border
            {
                Width = w, Height = h, CornerRadius = new CornerRadius(radius), Background = Faint, ClipToBounds = true,
                Child = Placeholder(Math.Min(w, h)),
            };
        }

        public static TextBlock Placeholder(double size)
        {
            return new TextBlock
            {
                Text = GMusic, FontFamily = Icons, FontSize = Math.Max(12, size * 0.38), Foreground = Soft,
                HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center,
            };
        }

        public static Grid SliderRow(string glyph, SliderBar bar, Thickness margin)
        {
            var g = new Grid { Margin = margin };
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            g.Children.Add(new TextBlock { Text = glyph, FontFamily = Icons, FontSize = 13, Foreground = Soft, VerticalAlignment = VerticalAlignment.Center, Width = 22 });
            bar.Root.Margin = new Thickness(6, 0, 0, 0);
            System.Windows.Controls.Grid.SetColumn(bar.Root, 1);
            g.Children.Add(bar.Root);
            return g;
        }

        /// <summary>Abas/segmentos lado a lado; devolve os segmentos para marcar o escolhido.</summary>
        public static Border Segmented(string[] labels, Action<int> onPick, out Border[] segs, double fontSize = 12)
        {
            var grid = new System.Windows.Controls.Primitives.UniformGrid { Rows = 1 };
            var arr = new Border[labels.Length];
            for (int i = 0; i < labels.Length; i++)
            {
                var idx = i;
                var b = new Border
                {
                    CornerRadius = new CornerRadius(11), Padding = new Thickness(6, 6, 6, 6), Background = Brushes.Transparent,
                    Child = new TextBlock { Text = labels[i], FontFamily = Font, Foreground = Soft, FontSize = fontSize, FontWeight = FontWeights.SemiBold, HorizontalAlignment = HorizontalAlignment.Center },
                };
                Clickable(b, () => onPick(idx), Brushes.Transparent, Faint);
                arr[i] = b;
                grid.Children.Add(b);
            }
            segs = arr;
            return new Border { CornerRadius = new CornerRadius(14), Background = Faint, Padding = new Thickness(3), Child = grid };
        }

        public static void MarkSeg(Border[] segs, int selected)
        {
            for (int i = 0; i < segs.Length; i++)
            {
                var on = i == selected;
                segs[i].Tag = on ? "on" : null;
                segs[i].Background = on ? White : Brushes.Transparent;
                ((TextBlock)segs[i].Child).Foreground = on ? Brushes.Black : Soft;
            }
        }
    }
}
