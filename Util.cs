using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.IO.Compression;
using System.Net.Http;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using System.Windows.Media.Imaging;

namespace YTCutter;

public static class TimeUtil
{
    // "2" → 2:00, "213" → 2:13, "2 13" / "2.13" / "2:13" → 2:13, "10213" → 1:02:13
    // duration을 알면 "45"처럼 분으로 보면 영상보다 긴 값은 초로 해석
    public static bool TryParse(string text, out double seconds, double duration = 0)
    {
        seconds = 0;
        text = text.Trim();
        if (text.Length == 0) return false;

        string[] parts;
        if (text.Contains(':'))
            parts = text.Split(':');
        else if (Regex.IsMatch(text, @"[\s.,]"))
            parts = Regex.Split(text, @"[\s.,]+");
        else if (text.All(char.IsDigit))
        {
            if (text.Length <= 2)
            {
                var n = int.Parse(text);
                seconds = n * 60;
                if (duration > 0 && seconds > duration && n <= duration) seconds = n;
                return true;
            }
            var rest = text[..^2];
            parts = rest.Length > 2 ? [rest[..^2], rest[^2..], text[^2..]] : [rest, text[^2..]];
        }
        else return false;

        if (parts.Length > 3 || parts.Any(p => p.Length == 0)) return false;
        double total = 0;
        foreach (var p in parts)
        {
            if (!double.TryParse(p, NumberStyles.Float, CultureInfo.InvariantCulture, out var v) || v < 0) return false;
            total = total * 60 + v;
        }
        seconds = total;
        return true;
    }

    // 1:23, 1:02:03
    public static string Fmt(double seconds)
    {
        if (seconds < 0 || double.IsNaN(seconds)) seconds = 0;
        var t = TimeSpan.FromSeconds(Math.Floor(seconds));
        return t.TotalHours >= 1
            ? $"{(int)t.TotalHours}:{t.Minutes:00}:{t.Seconds:00}"
            : $"{t.Minutes}:{t.Seconds:00}";
    }

    // 파일 이름용: 1m23s, 1h02m03s
    public static string Stamp(double seconds)
    {
        var t = TimeSpan.FromSeconds(Math.Floor(Math.Max(0, seconds)));
        return t.TotalHours >= 1
            ? $"{(int)t.TotalHours}h{t.Minutes:00}m{t.Seconds:00}s"
            : $"{t.Minutes}m{t.Seconds:00}s";
    }

    public static string Inv(double v) => v.ToString("0.###", CultureInfo.InvariantCulture);
}

public class AppSettings
{
    public string SaveFolder { get; set; } =
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Downloads", "YT Cutter");
    public bool OpenAfterDownload { get; set; } = true;
    public int Format { get; set; }
    public int CutMode { get; set; }
    public DateTime LastYtDlpUpdate { get; set; }
    public bool DarkTheme { get; set; }

    static string FilePath => Path.Combine(Tools.AppDir, "settings.json");

    public static AppSettings Load()
    {
        try { return JsonSerializer.Deserialize<AppSettings>(File.ReadAllText(FilePath)) ?? new(); }
        catch { return new(); }
    }

    public void Save()
    {
        try
        {
            Directory.CreateDirectory(Tools.AppDir);
            File.WriteAllText(FilePath, JsonSerializer.Serialize(this));
        }
        catch { }
    }
}

public static class YouTube
{
    public static readonly HttpClient Http = CreateHttp();

    static HttpClient CreateHttp()
    {
        var http = new HttpClient { Timeout = TimeSpan.FromSeconds(15) };
        http.DefaultRequestHeaders.UserAgent.ParseAdd("Mozilla/5.0 YTCutter/1.0");
        return http;
    }

    static readonly Regex IdRegex = new(@"(?:v=|youtu\.be/|shorts/|embed/|live/)([A-Za-z0-9_-]{11})");

    public static string? ExtractId(string url)
    {
        var m = IdRegex.Match(url);
        return m.Success ? m.Groups[1].Value : null;
    }

    public static async Task<BitmapImage?> GetThumbnailAsync(string id, CancellationToken ct)
    {
        foreach (var name in new[] { "maxresdefault", "hqdefault" })
        {
            try
            {
                var bytes = await Http.GetByteArrayAsync($"https://i.ytimg.com/vi/{id}/{name}.jpg", ct);
                var bmp = new BitmapImage();
                bmp.BeginInit();
                bmp.CacheOption = BitmapCacheOption.OnLoad;
                bmp.StreamSource = new MemoryStream(bytes);
                bmp.EndInit();
                bmp.Freeze();
                return bmp;
            }
            catch (OperationCanceledException) { throw; }
            catch { }
        }
        return null;
    }

    public static async Task<(string Title, string Channel)?> GetInfoAsync(string url, CancellationToken ct)
    {
        try
        {
            var json = await Http.GetStringAsync(
                "https://www.youtube.com/oembed?format=json&url=" + Uri.EscapeDataString(url), ct);
            using var doc = JsonDocument.Parse(json);
            return (doc.RootElement.GetProperty("title").GetString() ?? "",
                    doc.RootElement.GetProperty("author_name").GetString() ?? "");
        }
        catch (OperationCanceledException) { throw; }
        catch { return null; }
    }

    public static async Task<double> GetDurationAsync(string url, CancellationToken ct)
    {
        var output = new StringBuilder();
        var args = new List<string> { "--skip-download", "--no-playlist", "--no-warnings", "--print", "%(duration)s" };
        args.AddRange(Tools.JsRuntimeArgs());
        args.AddRange(["--", url]);
        await ProcessRunner.RunAsync(Tools.YtDlp, args, l => output.AppendLine(l), _ => { }, ct);
        return double.TryParse(output.ToString().Trim(), NumberStyles.Float, CultureInfo.InvariantCulture, out var d) ? d : 0;
    }
}

public static class ProcessRunner
{
    public static async Task<int> RunAsync(string exe, IEnumerable<string> args,
        Action<string> onOut, Action<string> onErr, CancellationToken ct = default)
    {
        var psi = new ProcessStartInfo(exe)
        {
            UseShellExecute = false,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            CreateNoWindow = true,
            StandardOutputEncoding = Encoding.UTF8,
            StandardErrorEncoding = Encoding.UTF8,
        };
        foreach (var a in args) psi.ArgumentList.Add(a);
        psi.Environment["PYTHONIOENCODING"] = "utf-8";
        psi.Environment["PYTHONUTF8"] = "1";

        using var p = new Process { StartInfo = psi };
        p.OutputDataReceived += (_, e) => { if (e.Data != null) onOut(e.Data); };
        p.ErrorDataReceived += (_, e) => { if (e.Data != null) onErr(e.Data); };
        p.Start();
        p.BeginOutputReadLine();
        p.BeginErrorReadLine();
        using (ct.Register(() => { try { if (!p.HasExited) p.Kill(entireProcessTree: true); } catch { } }))
            await p.WaitForExitAsync();
        ct.ThrowIfCancellationRequested();
        return p.ExitCode;
    }
}

public static class Tools
{
    public static string AppDir { get; } =
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "YTCutter");
    public static string Dir { get; } = Path.Combine(AppDir, "tools");
    public static string YtDlp => Path.Combine(Dir, "yt-dlp.exe");
    public static string Ffmpeg => Path.Combine(Dir, "ffmpeg.exe");
    public static string Ffprobe => Path.Combine(Dir, "ffprobe.exe");
    public static string Deno => Path.Combine(Dir, "deno.exe");

    const string YtDlpUrl = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp.exe";
    const string FfmpegUrl = "https://github.com/BtbN/FFmpeg-Builds/releases/download/latest/ffmpeg-master-latest-win64-gpl.zip";
    const string DenoUrl = "https://github.com/denoland/deno/releases/latest/download/deno-x86_64-pc-windows-msvc.zip";

    static string? FindOnPath(string exe) =>
        (Environment.GetEnvironmentVariable("PATH") ?? "")
            .Split(';', StringSplitOptions.RemoveEmptyEntries)
            .Select(d => Path.Combine(d.Trim(), exe))
            .FirstOrDefault(File.Exists);

    // 최신 yt-dlp는 유튜브 처리에 자바스크립트 실행기(deno 또는 node)가 필요함
    public static List<string> JsRuntimeArgs()
    {
        if (File.Exists(Deno)) return ["--js-runtimes", "deno:" + Deno];
        var node = FindOnPath("node.exe");
        return node != null ? ["--js-runtimes", "node:" + node] : [];
    }

    public static bool NeedsSetup =>
        !File.Exists(YtDlp) || !File.Exists(Ffmpeg) || !File.Exists(Ffprobe) || JsRuntimeArgs().Count == 0;

    public static async Task EnsureAsync(Action<string, double> report, CancellationToken ct = default)
    {
        Directory.CreateDirectory(Dir);
        using var http = new HttpClient { Timeout = Timeout.InfiniteTimeSpan };
        http.DefaultRequestHeaders.UserAgent.ParseAdd("YTCutter/1.0");

        if (!File.Exists(YtDlp))
            await DownloadAsync(http, YtDlpUrl, YtDlp, "yt-dlp", report, ct);

        if (!File.Exists(Ffmpeg) || !File.Exists(Ffprobe))
        {
            var zip = Path.Combine(Dir, "ffmpeg.zip");
            await DownloadAsync(http, FfmpegUrl, zip, "ffmpeg (약 150MB)", report, ct);
            report("ffmpeg 압축 푸는 중…", 100);
            await Task.Run(() => Extract(zip, "ffmpeg.exe", "ffprobe.exe"), ct);
            File.Delete(zip);
        }

        if (JsRuntimeArgs().Count == 0)
        {
            var zip = Path.Combine(Dir, "deno.zip");
            await DownloadAsync(http, DenoUrl, zip, "deno", report, ct);
            await Task.Run(() => Extract(zip, "deno.exe"), ct);
            File.Delete(zip);
        }
        report("준비 완료!", 100);
    }

    static async Task DownloadAsync(HttpClient http, string url, string dest, string name,
        Action<string, double> report, CancellationToken ct)
    {
        var part = dest + ".part";
        using (var resp = await http.GetAsync(url, HttpCompletionOption.ResponseHeadersRead, ct))
        {
            resp.EnsureSuccessStatusCode();
            var total = resp.Content.Headers.ContentLength ?? 0;
            await using var src = await resp.Content.ReadAsStreamAsync(ct);
            await using var dst = File.Create(part);
            var buf = new byte[81920];
            long done = 0;
            int n;
            var last = DateTime.MinValue;
            while ((n = await src.ReadAsync(buf, ct)) > 0)
            {
                await dst.WriteAsync(buf.AsMemory(0, n), ct);
                done += n;
                if ((DateTime.Now - last).TotalMilliseconds > 150)
                {
                    last = DateTime.Now;
                    var pct = total > 0 ? done * 100.0 / total : 0;
                    report($"{name} 받는 중… {done / 1048576.0:0.0}MB" + (total > 0 ? $" / {total / 1048576.0:0.0}MB" : ""), pct);
                }
            }
        }
        File.Move(part, dest, overwrite: true);
    }

    static void Extract(string zipPath, params string[] names)
    {
        using var zip = ZipFile.OpenRead(zipPath);
        foreach (var entry in zip.Entries)
            if (names.Contains(entry.Name, StringComparer.OrdinalIgnoreCase))
                entry.ExtractToFile(Path.Combine(Dir, entry.Name), overwrite: true);
    }

    public static async Task<double> ProbeDurationAsync(string file)
    {
        var output = new StringBuilder();
        await ProcessRunner.RunAsync(Ffprobe,
            ["-v", "error", "-show_entries", "format=duration", "-of", "default=nw=1:nk=1", file],
            l => output.AppendLine(l), _ => { });
        return double.TryParse(output.ToString().Trim(), NumberStyles.Float, CultureInfo.InvariantCulture, out var d) ? d : 0;
    }
}
