using System;
using System.Collections.Generic;
using System.IO;
using System.Globalization;

namespace CapsulaDock
{
    /// <summary>Configurações simples em %APPDATA%\CapsulaDock\config.ini (chave=valor).</summary>
    public class Config
    {
        public string Host = "";
        public int Port = 47810;
        public string Code = "";
        public string Device = "";
        public double Left = double.NaN;
        public double Top = double.NaN;
        public bool Topmost = true;
        public bool Compact = false;
        /// <summary>FREE (arrastar) ou canto/meio: TL, TC, TR, BL, BC, BR.</summary>
        public string Anchor = "FREE";
        public bool ShowVolume = true;
        public bool AlbumColor = true;
        public bool Notify = false;
        public bool Hotkeys = true;
        public bool ShowControls = false;
        public bool AutoCheck = true;
        public bool ShowTab = true;
        public bool MediaKeys = false;
        public bool ShowNav = true;
        /// <summary>Layout do dock: A barra, B ilha, C widget, D gaveta, E lateral.</summary>
        public string Layout = "A";
        public double Scale = 1.0;
        public double Opacity = 1.0;

        static string Dir => Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "CapsulaDock");
        static string FilePath => Path.Combine(Dir, "config.ini");

        public bool Paired => !string.IsNullOrEmpty(Host) && !string.IsNullOrEmpty(Code);

        public static Config Load()
        {
            var c = new Config();
            try
            {
                if (!File.Exists(FilePath)) return c;
                var d = new Dictionary<string, string>();
                foreach (var line in File.ReadAllLines(FilePath))
                {
                    var i = line.IndexOf('=');
                    if (i > 0) d[line.Substring(0, i).Trim()] = line.Substring(i + 1).Trim();
                }
                string v;
                if (d.TryGetValue("host", out v)) c.Host = v;
                if (d.TryGetValue("port", out v)) int.TryParse(v, out c.Port);
                if (d.TryGetValue("code", out v)) c.Code = v;
                if (d.TryGetValue("device", out v)) c.Device = v;
                if (d.TryGetValue("left", out v)) double.TryParse(v, NumberStyles.Float, CultureInfo.InvariantCulture, out c.Left);
                if (d.TryGetValue("top", out v)) double.TryParse(v, NumberStyles.Float, CultureInfo.InvariantCulture, out c.Top);
                if (d.TryGetValue("topmost", out v)) c.Topmost = v == "1";
                if (d.TryGetValue("compact", out v)) c.Compact = v == "1";
                if (d.TryGetValue("anchor", out v) && v.Length > 0) c.Anchor = v;
                if (d.TryGetValue("volume", out v)) c.ShowVolume = v == "1";
                if (d.TryGetValue("album", out v)) c.AlbumColor = v == "1";
                if (d.TryGetValue("notify", out v)) c.Notify = v == "1";
                if (d.TryGetValue("hotkeys", out v)) c.Hotkeys = v == "1";
                if (d.TryGetValue("controls", out v)) c.ShowControls = v == "1";
                if (d.TryGetValue("autocheck", out v)) c.AutoCheck = v == "1";
                if (d.TryGetValue("tab", out v)) c.ShowTab = v == "1";
                if (d.TryGetValue("mediakeys", out v)) c.MediaKeys = v == "1";
                if (d.TryGetValue("nav", out v)) c.ShowNav = v == "1";
                if (d.TryGetValue("layout", out v) && v.Length == 1) c.Layout = v;
                if (d.TryGetValue("scale", out v)) double.TryParse(v, NumberStyles.Float, CultureInfo.InvariantCulture, out c.Scale);
                if (d.TryGetValue("opacity", out v)) double.TryParse(v, NumberStyles.Float, CultureInfo.InvariantCulture, out c.Opacity);
                if (c.Scale < 0.7 || c.Scale > 1.5) c.Scale = 1.0;
                if (c.Opacity < 0.5 || c.Opacity > 1) c.Opacity = 1.0;
                if (c.Port <= 0) c.Port = 47810;
            }
            catch { }
            return c;
        }

        public void Save()
        {
            try
            {
                Directory.CreateDirectory(Dir);
                File.WriteAllLines(FilePath, new[]
                {
                    "host=" + Host,
                    "port=" + Port,
                    "code=" + Code,
                    "device=" + Device,
                    "left=" + (double.IsNaN(Left) ? "" : Left.ToString(CultureInfo.InvariantCulture)),
                    "top=" + (double.IsNaN(Top) ? "" : Top.ToString(CultureInfo.InvariantCulture)),
                    "topmost=" + (Topmost ? "1" : "0"),
                    "compact=" + (Compact ? "1" : "0"),
                    "anchor=" + Anchor,
                    "volume=" + (ShowVolume ? "1" : "0"),
                    "album=" + (AlbumColor ? "1" : "0"),
                    "notify=" + (Notify ? "1" : "0"),
                    "hotkeys=" + (Hotkeys ? "1" : "0"),
                    "controls=" + (ShowControls ? "1" : "0"),
                    "autocheck=" + (AutoCheck ? "1" : "0"),
                    "tab=" + (ShowTab ? "1" : "0"),
                    "mediakeys=" + (MediaKeys ? "1" : "0"),
                    "nav=" + (ShowNav ? "1" : "0"),
                    "layout=" + Layout,
                    "scale=" + Scale.ToString(CultureInfo.InvariantCulture),
                    "opacity=" + Opacity.ToString(CultureInfo.InvariantCulture),
                });
            }
            catch { }
        }

        // ---------- iniciar com o Windows ----------

        const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";

        public static bool AutoStart
        {
            get
            {
                try
                {
                    using (var k = Microsoft.Win32.Registry.CurrentUser.OpenSubKey(RunKey))
                        return k?.GetValue("CapsulaDock") != null;
                }
                catch { return false; }
            }
            set
            {
                try
                {
                    using (var k = Microsoft.Win32.Registry.CurrentUser.CreateSubKey(RunKey))
                    {
                        if (value) k.SetValue("CapsulaDock", "\"" + System.Reflection.Assembly.GetExecutingAssembly().Location + "\"");
                        else k.DeleteValue("CapsulaDock", false);
                    }
                }
                catch { }
            }
        }
    }
}
