using System;
using System.IO;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace CapsulaDock
{
    /// <summary>Janela com a tela do celular ao vivo (só para ver).</summary>
    public class MirrorWindow : Window
    {
        readonly Config cfg;
        readonly Image img = new Image { Stretch = Stretch.Uniform };
        readonly TextBlock msg = new TextBlock
        {
            Foreground = Brushes.White, FontSize = 14, TextWrapping = TextWrapping.Wrap, TextAlignment = TextAlignment.Center,
            HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(24),
        };
        readonly CancellationTokenSource cts = new CancellationTokenSource();
        bool sizedOnce;

        public MirrorWindow(Config cfg)
        {
            this.cfg = cfg;
            Title = "Tela do celular — Capsula";
            Width = 380;
            Height = 760;
            Background = Brushes.Black;
            WindowStartupLocation = WindowStartupLocation.CenterScreen;
            try { Icon = BitmapFrame.Create(new Uri(System.Reflection.Assembly.GetExecutingAssembly().Location)); } catch { }
            var g = new Grid();
            g.Children.Add(img);
            g.Children.Add(msg);
            Content = g;
            msg.Text = "Pedindo a tela ao celular…";
            // clique na mensagem: pede de novo
            msg.MouseLeftButtonUp += (s, e) => { Link.Command(cfg, "mirror"); msg.Text = "Pedindo a tela ao celular…"; };
            Loaded += (s, e) => { Link.Command(cfg, "mirror"); Loop(); };
            Closed += (s, e) => { cts.Cancel(); Link.Command(cfg, "mirrorStop"); };
        }

        async void Loop()
        {
            long no = 0;
            var startedAt = DateTime.UtcNow;
            while (!cts.IsCancellationRequested)
            {
                try
                {
                    var f = await Link.NextFrame(cfg, no, cts.Token);
                    if (f.Bytes != null)
                    {
                        no = f.No;
                        ShowFrame(f.Bytes);
                        msg.Visibility = Visibility.Collapsed;
                        continue;
                    }
                    msg.Visibility = Visibility.Visible;
                    if (f.Status == "pending")
                        msg.Text = "No celular, confirme o compartilhamento da tela (\"Iniciar\" / \"Compartilhar tela\").";
                    else if (f.Status == "off" && (DateTime.UtcNow - startedAt).TotalSeconds > 6)
                        msg.Text = "O celular não está compartilhando a tela. Clique aqui para pedir de novo.";
                }
                catch (OperationCanceledException) { break; }
                catch (Exception)
                {
                    msg.Visibility = Visibility.Visible;
                    msg.Text = "Sem conexão com o celular. Tentando de novo…";
                    await Task.Delay(2000);
                }
            }
        }

        void ShowFrame(byte[] bytes)
        {
            try
            {
                var b = new BitmapImage();
                using (var ms = new MemoryStream(bytes))
                {
                    b.BeginInit();
                    b.CacheOption = BitmapCacheOption.OnLoad;
                    b.StreamSource = ms;
                    b.EndInit();
                }
                b.Freeze();
                img.Source = b;
                if (!sizedOnce && b.PixelWidth > 0)
                {
                    // ajusta a janela à proporção da tela do celular (uma vez)
                    sizedOnce = true;
                    var ratio = b.PixelHeight / (double)b.PixelWidth;
                    var maxH = SystemParameters.WorkArea.Height * 0.9;
                    var h = Math.Min(maxH, ActualWidth * ratio);
                    Height = h + (ActualHeight - ((FrameworkElement)Content).ActualHeight);
                    Width = h / ratio + (ActualWidth - ((FrameworkElement)Content).ActualWidth);
                }
            }
            catch { }
        }
    }
}
