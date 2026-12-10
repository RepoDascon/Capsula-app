using System;
using System.Collections;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Net;
using System.Net.Http;
using System.Reflection;
using System.Text;
using System.Threading.Tasks;
using System.Web.Script.Serialization;

namespace CapsulaDock
{
    public class UpdateInfo
    {
        public Version Version;
        public string ExeUrl;
    }

    /// <summary>Confere a última versão publicada no GitHub e troca o .exe por ela.</summary>
    public static class Updater
    {
        const string Latest = "https://api.github.com/repos/RepoDascon/Capsula-app/releases/latest";

        public static Version Current => Assembly.GetExecutingAssembly().GetName().Version;

        static HttpClient NewClient()
        {
            ServicePointManager.SecurityProtocol |= SecurityProtocolType.Tls12;
            var h = new HttpClient { Timeout = TimeSpan.FromSeconds(60) };
            h.DefaultRequestHeaders.UserAgent.ParseAdd("CapsulaDock/" + Current);
            return h;
        }

        /// <summary>Retorna a versão nova, ou null se já está na mais recente (ou sem internet).</summary>
        public static async Task<UpdateInfo> Check()
        {
            try
            {
                using (var http = NewClient())
                {
                    var json = await http.GetStringAsync(Latest);
                    var d = new JavaScriptSerializer().Deserialize<Dictionary<string, object>>(json);
                    string exe = null, ver = null;
                    foreach (var a in (IEnumerable)d["assets"])
                    {
                        var asset = (Dictionary<string, object>)a;
                        var name = Convert.ToString(asset["name"]);
                        var url = Convert.ToString(asset["browser_download_url"]);
                        if (name == "CapsulaDock.exe") exe = url;
                        if (name == "dock-version.txt") ver = url;
                    }
                    if (exe == null || ver == null) return null;
                    var text = (await http.GetStringAsync(ver)).Trim();
                    Version v;
                    if (!Version.TryParse(text, out v)) return null;
                    // Version "1.1.0" tem Revision -1; compara só os três primeiros números
                    var cur = new Version(Current.Major, Current.Minor, Math.Max(0, Current.Build));
                    var got = new Version(v.Major, v.Minor, Math.Max(0, v.Build));
                    return got > cur ? new UpdateInfo { Version = got, ExeUrl = exe } : null;
                }
            }
            catch { return null; }
        }

        /// <summary>Baixa o .exe novo, troca o atual depois que este fechar e abre de novo.</summary>
        public static async Task<bool> Apply(UpdateInfo info)
        {
            try
            {
                var me = Assembly.GetExecutingAssembly().Location;
                var tmp = Path.Combine(Path.GetTempPath(), "CapsulaDock-novo.exe");
                using (var http = NewClient())
                    File.WriteAllBytes(tmp, await http.GetByteArrayAsync(info.ExeUrl));
                var cmd = Path.Combine(Path.GetTempPath(), "CapsulaDock-atualizar.cmd");
                File.WriteAllText(cmd,
                    "@echo off\r\n" +
                    "timeout /t 2 /nobreak >nul\r\n" +
                    "copy /y \"" + tmp + "\" \"" + me + "\" >nul\r\n" +
                    "start \"\" \"" + me + "\"\r\n" +
                    "del \"" + tmp + "\"\r\n" +
                    "del \"%~f0\"\r\n", Encoding.Default);
                Process.Start(new ProcessStartInfo("cmd.exe", "/c \"" + cmd + "\"")
                {
                    CreateNoWindow = true,
                    UseShellExecute = false,
                    WindowStyle = ProcessWindowStyle.Hidden,
                });
                return true;
            }
            catch { return false; }
        }
    }
}
