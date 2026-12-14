using System;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;

namespace CapsulaDock
{
    /// <summary>Barra fina arrastável (brilho, lanterna…). Avisa o valor de 0 a 1.</summary>
    public class SliderBar
    {
        public readonly Grid Root;
        readonly Border fill;
        double frac;
        DateTime sentAt = DateTime.MinValue;
        public bool Dragging { get; private set; }
        /// <summary>(valor 0..1, final): final = soltou o mouse.</summary>
        public Action<double, bool> Changed;

        public SliderBar(Brush track, Brush color)
        {
            Root = new Grid { Height = 12, Cursor = Cursors.Hand, Background = Brushes.Transparent };
            Root.Children.Add(new Border { Height = 4, CornerRadius = new CornerRadius(2), Background = track, VerticalAlignment = VerticalAlignment.Center });
            fill = new Border
            {
                Height = 4, CornerRadius = new CornerRadius(2), Background = color,
                HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Center, Width = 0,
            };
            Root.Children.Add(fill);
            Root.SizeChanged += (s, e) => Update();
            Root.MouseLeftButtonDown += (s, e) =>
            {
                e.Handled = true;
                Dragging = true;
                Root.CaptureMouse();
                From(e.GetPosition(Root).X, false);
            };
            Root.MouseMove += (s, e) => { if (Dragging) From(e.GetPosition(Root).X, false); };
            Root.MouseLeftButtonUp += (s, e) =>
            {
                if (!Dragging) return;
                e.Handled = true;
                From(e.GetPosition(Root).X, true);
                Dragging = false;
                Root.ReleaseMouseCapture();
            };
        }

        /// <summary>Mostra um valor vindo do celular (ignorado enquanto arrasta).</summary>
        public void Set(double f)
        {
            if (Dragging) return;
            frac = Math.Max(0, Math.Min(1, f));
            Update();
        }

        void From(double x, bool final)
        {
            var w = Root.ActualWidth;
            if (w <= 0) return;
            frac = Math.Max(0, Math.Min(1, x / w));
            Update();
            // não inunda o celular enquanto arrasta
            if (final || (DateTime.UtcNow - sentAt).TotalMilliseconds > 120)
            {
                sentAt = DateTime.UtcNow;
                Changed?.Invoke(frac, final);
            }
        }

        void Update()
        {
            var w = Root.ActualWidth;
            fill.Width = w > 0 ? w * frac : 0;
        }
    }
}
