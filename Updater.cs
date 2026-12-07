using System.Diagnostics;
using System.IO;
using System.Net.Http;
using System.Reflection;
using System.Text.Json;

namespace YTCutter;

// GitHub Releases의 최신 버전을 확인하고, 실행 중인 exe를 새 버전으로 바꿔치기함
public static class Updater
{
    const string Repo = "GGang910/yt-cutter";
    const string AssetName = "YTCutter.exe";
    public const string ReleasesPage = $"https://github.com/{Repo}/releases/latest";

    public record Release(Version Version, string DownloadUrl);

    public static Version Current { get; } = Normalize(Assembly.GetExecutingAssembly().GetName().Version);

    static Version Normalize(Version? v) => v == null ? new(0, 0, 0) : new(v.Major, v.Minor, Math.Max(v.Build, 0));

    public static async Task<Release?> CheckAsync()
    {
        using var req = new HttpRequestMessage(HttpMethod.Get, $"https://api.github.com/repos/{Repo}/releases/latest");
        req.Headers.Accept.ParseAdd("application/vnd.github+json");
        using var resp = await YouTube.Http.SendAsync(req);
        if (!resp.IsSuccessStatusCode) return null;

        using var doc = JsonDocument.Parse(await resp.Content.ReadAsStringAsync());
        var tag = doc.RootElement.GetProperty("tag_name").GetString()?.TrimStart('v', 'V');
        if (!Version.TryParse(tag, out var latest) || Normalize(latest) <= Current) return null;

        foreach (var asset in doc.RootElement.GetProperty("assets").EnumerateArray())
            if (asset.GetProperty("name").GetString() == AssetName)
                return new Release(Normalize(latest), asset.GetProperty("browser_download_url").GetString()!);
        return null;
    }

    public static async Task ApplyAsync(Release release, Action<double> progress)
    {
        var exe = Environment.ProcessPath!;
        var newExe = exe + ".new";
        var oldExe = exe + ".old";

        using (var http = new HttpClient { Timeout = Timeout.InfiniteTimeSpan })
        {
            http.DefaultRequestHeaders.UserAgent.ParseAdd("YTCutter");
            using var resp = await http.GetAsync(release.DownloadUrl, HttpCompletionOption.ResponseHeadersRead);
            resp.EnsureSuccessStatusCode();
            var total = resp.Content.Headers.ContentLength ?? 0;
            await using var src = await resp.Content.ReadAsStreamAsync();
            await using var dst = File.Create(newExe);
            var buf = new byte[81920];
            long done = 0;
            int n;
            while ((n = await src.ReadAsync(buf)) > 0)
            {
                await dst.WriteAsync(buf.AsMemory(0, n));
                done += n;
                if (total > 0) progress(done * 100.0 / total);
            }
        }

        // 실행 중인 exe는 지울 수 없지만 이름은 바꿀 수 있음
        if (File.Exists(oldExe)) File.Delete(oldExe);
        File.Move(exe, oldExe);
        File.Move(newExe, exe);
        Process.Start(new ProcessStartInfo(exe) { UseShellExecute = true });
    }

    // 지난번 업데이트에서 남은 옛날 exe 정리
    public static void CleanupOld()
    {
        try
        {
            var exe = Environment.ProcessPath;
            if (exe != null)
            {
                if (File.Exists(exe + ".old")) File.Delete(exe + ".old");
                if (File.Exists(exe + ".new")) File.Delete(exe + ".new");
            }
        }
        catch { }
    }
}
