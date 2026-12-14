using System;
using System.Collections.Generic;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using System.Web.Script.Serialization;

namespace CapsulaDock
{
    public class Phone
    {
        public string Host;
        public string Name;
        public int Port;
    }

    public class MediaState
    {
        public long Version;
        public bool Has;
        public string Title = "";
        public string Artist = "";
        public string App = "";
        public bool Playing;
        public long Pos;
        public long Dur;
        public long Art;
        public string Device = "";
        public int Vol = -1;
        public int VolMax = 15;
        // controles do painel da Cápsula
        public bool Torch;
        public int TorchLevel = 1, TorchMax = 1;
        /// <summary>-1 sem Galaxy Buds; -2 conectados sem modo conhecido; 0 desligado, 1 cancelar, 2 ambiente.</summary>
        public int Noise = -1;
        /// <summary>Brilho 1..255, ou -1 se a Cápsula não tem permissão de mudar.</summary>
        public int Bright = -1;
        public bool CanShot, CanLock;
        /// <summary>A Cápsula pode deslizar a tela (modo Acessibilidade).</summary>
        public bool CanScroll;
        /// <summary>Muda quando a fila muda; Queue = quantas músicas há depois da atual (0 = sem fila).</summary>
        public long Qv;
        public int QueueCount;
        public DateTime ReceivedAt;

        /// <summary>Posição estimada agora (o celular só manda quando algo muda).</summary>
        public long PosNow
        {
            get
            {
                if (!Playing) return Pos;
                var p = Pos + (long)(DateTime.UtcNow - ReceivedAt).TotalMilliseconds;
                return Dur > 0 ? Math.Min(p, Dur) : p;
            }
        }
    }

    /// <summary>Conversa com a Cápsula no celular, pela rede Wi-Fi local.</summary>
    public static class Link
    {
        public const int DiscoveryPort = 47811;

        static readonly HttpClient Http = new HttpClient { Timeout = TimeSpan.FromSeconds(30) };
        static readonly JavaScriptSerializer Json = new JavaScriptSerializer();

        /// <summary>Procura celulares com a Cápsula na rede (broadcast UDP).</summary>
        public static async Task<List<Phone>> Discover(int waitMs = 2000)
        {
            var found = new Dictionary<string, Phone>();
            using (var udp = new UdpClient(0))
            {
                udp.EnableBroadcast = true;
                var msg = Encoding.ASCII.GetBytes("CAPSULA_DISCOVER");
                var targets = new List<IPAddress> { IPAddress.Broadcast };
                targets.AddRange(SubnetBroadcasts());
                foreach (var t in targets.Distinct())
                {
                    try { await udp.SendAsync(msg, msg.Length, new IPEndPoint(t, DiscoveryPort)); } catch { }
                }
                var until = DateTime.UtcNow.AddMilliseconds(waitMs);
                while (DateTime.UtcNow < until)
                {
                    var left = until - DateTime.UtcNow;
                    var recv = udp.ReceiveAsync();
                    var done = await Task.WhenAny(recv, Task.Delay(left));
                    if (done != recv) break;
                    try
                    {
                        var r = recv.Result;
                        var parts = Encoding.UTF8.GetString(r.Buffer).Split('|');
                        if (parts.Length >= 3 && parts[0] == "CAPSULA")
                        {
                            int port;
                            int.TryParse(parts[2], out port);
                            var host = r.RemoteEndPoint.Address.ToString();
                            found[host] = new Phone { Host = host, Name = parts[1], Port = port > 0 ? port : 47810 };
                        }
                    }
                    catch { }
                }
            }
            return found.Values.ToList();
        }

        /// <summary>Endereços de broadcast de cada rede do PC (o 255.255.255.255 às vezes só sai por uma placa).</summary>
        static IEnumerable<IPAddress> SubnetBroadcasts()
        {
            var list = new List<IPAddress>();
            try
            {
                foreach (var ni in NetworkInterface.GetAllNetworkInterfaces())
                {
                    if (ni.OperationalStatus != OperationalStatus.Up) continue;
                    if (ni.NetworkInterfaceType == NetworkInterfaceType.Loopback) continue;
                    foreach (var ua in ni.GetIPProperties().UnicastAddresses)
                    {
                        if (ua.Address.AddressFamily != AddressFamily.InterNetwork || ua.IPv4Mask == null) continue;
                        var ip = ua.Address.GetAddressBytes();
                        var mask = ua.IPv4Mask.GetAddressBytes();
                        var b = new byte[4];
                        for (int i = 0; i < 4; i++) b[i] = (byte)(ip[i] | ~mask[i]);
                        list.Add(new IPAddress(b));
                    }
                }
            }
            catch { }
            return list;
        }

        static string Url(Config c, string path, string extra = "")
        {
            return "http://" + c.Host + ":" + c.Port + path + "?k=" + Uri.EscapeDataString(c.Code) + extra;
        }

        /// <summary>Confere host e código. Retorna o nome do celular, ou null.</summary>
        public static async Task<string> Hello(Config c)
        {
            try
            {
                using (var cts = new CancellationTokenSource(5000))
                {
                    var resp = await Http.GetAsync(Url(c, "/hello"), cts.Token);
                    if (!resp.IsSuccessStatusCode) return null;
                    var d = Json.Deserialize<Dictionary<string, object>>(await resp.Content.ReadAsStringAsync());
                    object dev;
                    return d.TryGetValue("device", out dev) ? Convert.ToString(dev) : "Celular";
                }
            }
            catch { return null; }
        }

        /// <summary>Espera o estado mudar (até ~20 s) e devolve o novo. Lança exceção sem conexão.</summary>
        public static async Task<MediaState> State(Config c, long knownVersion, CancellationToken ct)
        {
            var resp = await Http.GetAsync(Url(c, "/state", "&v=" + knownVersion), ct);
            if (resp.StatusCode == HttpStatusCode.Forbidden) throw new UnauthorizedAccessException();
            resp.EnsureSuccessStatusCode();
            var d = Json.Deserialize<Dictionary<string, object>>(await resp.Content.ReadAsStringAsync());
            Func<string, object> g = k => { object v; return d.TryGetValue(k, out v) ? v : null; };
            return new MediaState
            {
                Version = Convert.ToInt64(g("v") ?? 0),
                Has = Convert.ToBoolean(g("has") ?? false),
                Title = Convert.ToString(g("title") ?? ""),
                Artist = Convert.ToString(g("artist") ?? ""),
                App = Convert.ToString(g("app") ?? ""),
                Playing = Convert.ToBoolean(g("playing") ?? false),
                Pos = Convert.ToInt64(g("pos") ?? 0),
                Dur = Convert.ToInt64(g("dur") ?? 0),
                Art = Convert.ToInt64(g("art") ?? 0),
                Device = Convert.ToString(g("device") ?? ""),
                Vol = Convert.ToInt32(g("vol") ?? -1),
                VolMax = Math.Max(1, Convert.ToInt32(g("volMax") ?? 15)),
                Torch = Convert.ToBoolean(g("torch") ?? false),
                TorchLevel = Convert.ToInt32(g("torchLevel") ?? 1),
                TorchMax = Math.Max(1, Convert.ToInt32(g("torchMax") ?? 1)),
                Noise = Convert.ToInt32(g("noise") ?? -1),
                Bright = Convert.ToInt32(g("bright") ?? -1),
                CanShot = Convert.ToBoolean(g("canShot") ?? false),
                CanLock = Convert.ToBoolean(g("canLock") ?? false),
                CanScroll = Convert.ToBoolean(g("canScroll") ?? false),
                Qv = Convert.ToInt64(g("qv") ?? 0),
                QueueCount = Convert.ToInt32(g("queue") ?? 0),
                ReceivedAt = DateTime.UtcNow,
            };
        }

        public class QueueItem
        {
            public long Id;
            public string Title, Artist;
        }

        /// <summary>Próximas músicas da fila do player do celular.</summary>
        public static async Task<List<QueueItem>> Queue(Config c)
        {
            var list = new List<QueueItem>();
            try
            {
                using (var cts = new CancellationTokenSource(5000))
                {
                    var resp = await Http.GetAsync(Url(c, "/queue"), cts.Token);
                    if (!resp.IsSuccessStatusCode) return list;
                    var arr = Json.Deserialize<object[]>(await resp.Content.ReadAsStringAsync());
                    foreach (var o in arr ?? new object[0])
                    {
                        var d = o as Dictionary<string, object>;
                        if (d == null) continue;
                        list.Add(new QueueItem
                        {
                            Id = Convert.ToInt64(d["id"]),
                            Title = Convert.ToString(d["title"]),
                            Artist = Convert.ToString(d.ContainsKey("artist") ? d["artist"] : ""),
                        });
                    }
                }
            }
            catch { }
            return list;
        }

        public static async Task<byte[]> Art(Config c)
        {
            try
            {
                var resp = await Http.GetAsync(Url(c, "/art"));
                if (!resp.IsSuccessStatusCode) return null;
                return await resp.Content.ReadAsByteArrayAsync();
            }
            catch { return null; }
        }

        public static async void Command(Config c, string cmd, long? ms = null)
        {
            try
            {
                using (var cts = new CancellationTokenSource(5000))
                    await Http.GetAsync(Url(c, "/cmd", "&c=" + cmd + (ms.HasValue ? "&ms=" + ms.Value : "")), cts.Token);
            }
            catch { }
        }
    }
}
