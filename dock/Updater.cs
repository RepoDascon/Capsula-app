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

    public enum UpdateStatus { Newer, UpToDate, Error }

    public class UpdateResult
    {
        public UpdateStatus Status;
        public UpdateInfo Info;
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

        /// <summary>Versão instalada, no formato 1.2.3.</summary>
        public static string CurrentText => Current.Major + "." + Current.Minor + "." + Math.Max(0, Current.Build);

        /// <summary>Retorna a versão nova, ou null se já está na mais recente (ou sem internet).</summary>
        public static async Task<UpdateInfo> Check() => (await CheckDetailed()).Info;

        /// <summary>Confere e diz se há versão nova, se já está na mais recente ou se não deu para saber.</summary>
        public static async Task<UpdateResult> CheckDetailed()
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
                    if (exe == null || ver == null) return new UpdateResult { Status = UpdateStatus.Error };
                    var text = (await http.GetStringAsync(ver)).Trim();
                    Version v;
                    if (!Version.TryParse(text, out v)) return new UpdateResult { Status = UpdateStatus.Error };
                    // Version "1.1.0" tem Revision -1; compara só os três primeiros números
                    var cur = new Version(Current.Major, Current.Minor, Math.Max(0, Current.Build));
                    var got = new Version(v.Major, v.Minor, Math.Max(0, v.Build));
                    return got > cur
                        ? new UpdateResult { Status = UpdateStatus.Newer, Info = new UpdateInfo { Version = got, ExeUrl = exe } }
                        : new UpdateResult { Status = UpdateStatus.UpToDate };
                }
            }
            catch { return new UpdateResult { Status = UpdateStatus.Error }; }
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
                // espera este dock fechar e tenta trocar o arquivo por até ~20 s; abre de novo de qualquer jeito
                File.WriteAllText(cmd,
                    "@echo off\r\n" +
                    "set n=0\r\n" +
                    ":wait\r\n" +
                    "timeout /t 1 /nobreak >nul\r\n" +
                    "copy /y \"" + tmp + "\" \"" + me + "\" >nul 2>&1 && goto ok\r\n" +
                    "set /a n+=1\r\n" +
                    "if %n% lss 20 goto wait\r\n" +
                    "start \"\" \"" + me + "\"\r\n" +
                    "goto end\r\n" +
                    ":ok\r\n" +
                    "start \"\" \"" + me + "\" --atualizado\r\n" +
                    ":end\r\n" +
                    "del \"" + tmp + "\" >nul 2>&1\r\n" +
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
