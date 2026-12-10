using System;
using System.Threading;
using System.Windows;

namespace CapsulaDock
{
    public static class Program
    {
        [STAThread]
        public static void Main()
        {
            // uma cópia só
            bool first;
            using (var mutex = new Mutex(true, "CapsulaDock_SingleInstance", out first))
            {
                if (!first) return;
                var app = new Application { ShutdownMode = ShutdownMode.OnExplicitShutdown };
                var win = new DockWindow();
                win.Show();
                app.Run();
            }
        }
    }
}
