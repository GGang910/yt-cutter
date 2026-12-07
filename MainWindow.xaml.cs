using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Threading;
using Microsoft.Win32;

namespace YTCutter;

public partial class MainWindow : Window
{
    [DllImport("dwmapi.dll")]
    static extern int DwmSetWindowAttribute(IntPtr hwnd, int attr, ref int value, int size);

    enum DragMode { None, Seek, Start, End }

    readonly AppSettings _settings = AppSettings.Load();
    readonly DispatcherTimer _timer = new() { Interval = TimeSpan.FromMilliseconds(50) };
    readonly DispatcherTimer _urlTimer = new() { Interval = TimeSpan.FromMilliseconds(450) };
    CancellationTokenSource? _dlCts, _cutCts, _previewCts;
    string? _previewId, _currentFile, _lastCut;
    double _duration, _start, _end, _dragPos, _videoDuration;
    double? _previewStopAt;
    bool _playing;
    DragMode _drag;
    Updater.Release? _pendingUpdate;

    RadioButton[] FormatRadios => FormatChips.Children.OfType<RadioButton>().ToArray();
    RadioButton[] CutRadios => CutModeChips.Children.OfType<RadioButton>().ToArray();

    public MainWindow()
    {
        InitializeComponent();

        ApplyFolder();
        AppVersionText.Text = $"현재 버전 v{Updater.Current}";
        (_settings.DarkTheme ? DarkThemeRadio : LightThemeRadio).IsChecked = true;
        OpenAfterDlCheck.IsChecked = _settings.OpenAfterDownload;
        FormatRadios[Math.Clamp(_settings.Format, 0, FormatRadios.Length - 1)].IsChecked = true;
        CutRadios[Math.Clamp(_settings.CutMode, 0, CutRadios.Length - 1)].IsChecked = true;

        _timer.Tick += Timer_Tick;
        _timer.Start();
        _urlTimer.Tick += (_, _) => { _urlTimer.Stop(); _ = LoadPreview(UrlBox.Text.Trim()); };
        UpdateRangeUi();
    }

    protected override void OnSourceInitialized(EventArgs e)
    {
        base.OnSourceInitialized(e);
        var hwnd = new WindowInteropHelper(this).Handle;
        int round = 2;   // Windows 11 둥근 모서리
        DwmSetWindowAttribute(hwnd, 33, ref round, sizeof(int));
    }

    void Min_Click(object sender, RoutedEventArgs e) => WindowState = WindowState.Minimized;
    void Max_Click(object sender, RoutedEventArgs e) =>
        WindowState = WindowState == WindowState.Maximized ? WindowState.Normal : WindowState.Maximized;
    void Close_Click(object sender, RoutedEventArgs e) => Close();

    void Window_StateChanged(object? sender, EventArgs e)
    {
        var max = WindowState == WindowState.Maximized;
        RootGrid.Margin = max ? new Thickness(7) : new Thickness(0);   // 최대화 시 화면 밖으로 나가는 부분 보정
        MaxBtn.Content = max ? "" : "";
    }

    // ───────────────────────── 공통 ─────────────────────────

    async void Window_Loaded(object sender, RoutedEventArgs e)
    {
        Updater.CleanupOld();
        await SetupIfNeeded();
        _ = AutoUpdateYtDlp();
        await CheckAppUpdate(silent: true);
    }

    // 유튜브가 자주 바뀌니 yt-dlp는 하루에 한 번 알아서 업데이트
    async Task AutoUpdateYtDlp()
    {
        if (!File.Exists(Tools.YtDlp) || DateTime.Now - _settings.LastYtDlpUpdate < TimeSpan.FromDays(1)) return;
        try
        {
            if (await ProcessRunner.RunAsync(Tools.YtDlp, ["-U"], _ => { }, _ => { }) == 0)
            {
                _settings.LastYtDlpUpdate = DateTime.Now;
                _settings.Save();
            }
        }
        catch { }
    }

    // ───────────────────────── 앱 업데이트 ─────────────────────────

    async Task CheckAppUpdate(bool silent)
    {
        AppUpdateBtn.IsEnabled = false;
        if (!silent) AppVersionText.Text = "확인 중…";
        try
        {
            _pendingUpdate = await Updater.CheckAsync();
            AppVersionText.Text = $"현재 버전 v{Updater.Current}" + (_pendingUpdate == null ? (silent ? "" : " · 최신이에요") : "");
            if (_pendingUpdate != null)
            {
                UpdateBannerText.Text = $"새 버전 v{_pendingUpdate.Version}이 나왔어요";
                UpdateBanner.Visibility = Visibility.Visible;
            }
        }
        catch
        {
            AppVersionText.Text = $"현재 버전 v{Updater.Current}" + (silent ? "" : " · 확인하지 못했어요 (인터넷 연결 확인)");
        }
        finally { AppUpdateBtn.IsEnabled = true; }
    }

    async void CheckAppUpdate_Click(object sender, RoutedEventArgs e) => await CheckAppUpdate(silent: false);

    void DismissUpdate_Click(object sender, RoutedEventArgs e) => UpdateBanner.Visibility = Visibility.Collapsed;

    async void ApplyUpdate_Click(object sender, RoutedEventArgs e)
    {
        if (_pendingUpdate == null) return;
        UpdateButtons.Visibility = Visibility.Collapsed;
        UpdateProgress.Visibility = Visibility.Visible;
        UpdateBannerSub.Text = "새 버전 받는 중…";
        try
        {
            await Updater.ApplyAsync(_pendingUpdate, pct => Dispatcher.BeginInvoke(() => UpdateProgress.Value = pct));
            Application.Current.Shutdown();
        }
        catch (Exception ex)
        {
            UpdateBannerSub.Text = "자동 업데이트에 실패했어요. 다운로드 페이지를 열게요. (" + ex.Message + ")";
            UpdateProgress.Visibility = Visibility.Collapsed;
            Process.Start(new ProcessStartInfo(Updater.ReleasesPage) { UseShellExecute = true });
        }
    }

    async Task SetupIfNeeded()
    {
        if (!Tools.NeedsSetup) return;
        SetupOverlay.Visibility = Visibility.Visible;
        RetryBtn.Visibility = Visibility.Collapsed;
        try
        {
            await Tools.EnsureAsync((msg, pct) => Dispatcher.BeginInvoke(() =>
            {
                SetupText.Text = msg;
                SetupProgress.Value = pct;
            }));
            SetupOverlay.Visibility = Visibility.Collapsed;
        }
        catch (Exception ex)
        {
            SetupText.Text = "도구를 받지 못했어요. 인터넷 연결을 확인해 주세요.\n" + ex.Message;
            RetryBtn.Visibility = Visibility.Visible;
        }
    }

    async void Retry_Click(object sender, RoutedEventArgs e) => await SetupIfNeeded();

    void Window_Closing(object? sender, System.ComponentModel.CancelEventArgs e)
    {
        _dlCts?.Cancel();
        _cutCts?.Cancel();
        _previewCts?.Cancel();
    }

    void Nav_Checked(object sender, RoutedEventArgs e)
    {
        if (DownloadPage == null || CutPage == null || SettingsPage == null) return;
        DownloadPage.Visibility = NavDownload.IsChecked == true ? Visibility.Visible : Visibility.Collapsed;
        CutPage.Visibility = NavCut.IsChecked == true ? Visibility.Visible : Visibility.Collapsed;
        SettingsPage.Visibility = NavSettings.IsChecked == true ? Visibility.Visible : Visibility.Collapsed;
        if (NavCut.IsChecked != true) Pause();
        if (NavSettings.IsChecked == true) _ = LoadVersion();
    }

    static void OpenInExplorer(string args) => Process.Start(new ProcessStartInfo("explorer.exe", args));

    // ───────────────────────── 설정 ─────────────────────────

    void ApplyFolder()
    {
        FolderBox.Text = _settings.SaveFolder;
        SaveFolderLabel.Text = _settings.SaveFolder;
    }

    void ChooseFolder_Click(object sender, RoutedEventArgs e)
    {
        var dlg = new OpenFolderDialog();
        if (Directory.Exists(_settings.SaveFolder)) dlg.InitialDirectory = _settings.SaveFolder;
        if (dlg.ShowDialog(this) != true) return;
        _settings.SaveFolder = dlg.FolderName;
        _settings.Save();
        ApplyFolder();
    }

    void OpenFolder_Click(object sender, RoutedEventArgs e)
    {
        Directory.CreateDirectory(_settings.SaveFolder);
        OpenInExplorer($"\"{_settings.SaveFolder}\"");
    }

    void Theme_Checked(object sender, RoutedEventArgs e)
    {
        if (LightThemeRadio == null || DarkThemeRadio == null) return;
        _settings.DarkTheme = DarkThemeRadio.IsChecked == true;
        _settings.Save();
        Theme.Apply(_settings.DarkTheme);
    }

    void OpenAfterDl_Click(object sender, RoutedEventArgs e)
    {
        _settings.OpenAfterDownload = OpenAfterDlCheck.IsChecked == true;
        _settings.Save();
    }

    async Task LoadVersion()
    {
        if (!File.Exists(Tools.YtDlp)) return;
        var v = "";
        try { await ProcessRunner.RunAsync(Tools.YtDlp, ["--version"], l => v = l.Trim(), _ => { }); } catch { }
        YtDlpVersion.Text = v.Length > 0 ? "현재 버전 " + v : "버전을 확인하지 못했어요";
    }

    async void Update_Click(object sender, RoutedEventArgs e)
    {
        UpdateBtn.IsEnabled = false;
        YtDlpVersion.Text = "업데이트 중…";
        var last = "";
        try
        {
            var code = await ProcessRunner.RunAsync(Tools.YtDlp, ["-U"], l => last = l, l => last = l);
            await LoadVersion();
            if (code != 0) YtDlpVersion.Text = "업데이트 실패: " + last;
            else YtDlpVersion.Text += " · 최신이에요";
        }
        catch (Exception ex) { YtDlpVersion.Text = "오류: " + ex.Message; }
        finally { UpdateBtn.IsEnabled = true; }
    }

    // ───────────────────────── 다운로드: 미리보기 ─────────────────────────

    void Paste_Click(object sender, RoutedEventArgs e)
    {
        if (Clipboard.ContainsText()) UrlBox.Text = Clipboard.GetText().Trim();
    }

    void UrlBox_TextChanged(object sender, TextChangedEventArgs e)
    {
        UrlPlaceholder.Visibility = UrlBox.Text.Length == 0 ? Visibility.Visible : Visibility.Collapsed;
        _urlTimer.Stop();
        _urlTimer.Start();
    }

    async Task LoadPreview(string url)
    {
        var id = YouTube.ExtractId(url);
        if (id == _previewId) return;
        _previewCts?.Cancel();
        _previewId = id;
        _videoDuration = 0;
        if (id == null)
        {
            PreviewCard.Visibility = Visibility.Collapsed;
            return;
        }

        var ct = (_previewCts = new CancellationTokenSource()).Token;
        PreviewCard.Visibility = Visibility.Visible;
        ThumbBorder.Background = (Brush)FindResource("Surface2");
        VideoTitle.Text = "불러오는 중…";
        VideoChannel.Text = "";
        DurationBadge.Visibility = Visibility.Collapsed;

        var thumbTask = YouTube.GetThumbnailAsync(id, ct);
        var infoTask = YouTube.GetInfoAsync(url, ct);
        var durTask = Tools.NeedsSetup ? Task.FromResult(0.0) : YouTube.GetDurationAsync(url, ct);
        try
        {
            var bmp = await thumbTask;
            if (ct.IsCancellationRequested) return;
            if (bmp != null) ThumbBorder.Background = new ImageBrush(bmp) { Stretch = Stretch.UniformToFill };

            var info = await infoTask;
            if (ct.IsCancellationRequested) return;
            VideoTitle.Text = info?.Title ?? "제목을 불러오지 못했어요 (비공개·연령 제한 영상일 수 있어요)";
            VideoChannel.Text = info?.Channel ?? "";

            var d = await durTask;
            if (ct.IsCancellationRequested || d <= 0) return;
            _videoDuration = d;
            DurationText.Text = TimeUtil.Fmt(d);
            DurationBadge.Visibility = Visibility.Visible;
            SecStart.Text = "0:00";
            SecEnd.Text = TimeUtil.Fmt(d);
        }
        catch { }
    }

    // 칸에서 나가면 해석된 시간으로 정리해서 보여줌 (213 → 2:13)
    void SecBox_LostFocus(object sender, KeyboardFocusChangedEventArgs e)
    {
        var box = (TextBox)sender;
        if (!TimeUtil.TryParse(box.Text, out var t, _videoDuration)) return;
        if (_videoDuration > 0) t = Math.Min(t, _videoDuration);
        box.Text = TimeUtil.Fmt(t);
    }

    void Format_Checked(object sender, RoutedEventArgs e)
    {
        _settings.Format = Array.IndexOf(FormatRadios, sender);
        _settings.Save();
    }

    // ───────────────────────── 다운로드: 실행 ─────────────────────────

    void SetDlStatus(string text, bool error = false)
    {
        DlStatus.Text = text;
        DlStatus.Foreground = (Brush)FindResource(error ? "Accent" : "Muted");
    }

    void Log(string line)
    {
        DlLog.AppendText(line + Environment.NewLine);
        DlLog.ScrollToEnd();
    }

    void LogToggle_Click(object sender, RoutedEventArgs e)
    {
        var show = DlLog.Visibility != Visibility.Visible;
        DlLog.Visibility = show ? Visibility.Visible : Visibility.Collapsed;
        LogToggle.Content = show ? "로그 숨기기" : "로그 보기";
    }

    List<string> FormatArgs() => _settings.Format switch
    {
        1 => ["-f", "bv*+ba/b", "-S", "res:1080,vcodec:h264,acodec:m4a", "--merge-output-format", "mp4"],
        2 => ["-f", "bv*+ba/b", "-S", "res:720,vcodec:h264,acodec:m4a", "--merge-output-format", "mp4"],
        3 => ["-f", "ba/b", "-x", "--audio-format", "mp3", "--audio-quality", "0"],
        4 => ["-f", "ba[ext=m4a]/ba/b", "-x", "--audio-format", "m4a"],
        _ => ["-f", "bv*+ba/b", "-S", "res,vcodec:h264,acodec:m4a", "--merge-output-format", "mp4"],
    };

    async void Download_Click(object sender, RoutedEventArgs e)
    {
        var url = UrlBox.Text.Trim();
        if (url.Length == 0) { SetDlStatus("링크를 먼저 넣어 주세요.", true); return; }
        var folder = _settings.SaveFolder;
        Directory.CreateDirectory(folder);

        var args = new List<string>
        {
            "--newline", "--progress", "--no-playlist", "--encoding", "utf-8",
            "--ffmpeg-location", Tools.Dir,
            "-P", folder,
            "--print", "after_move:[FILE]%(filepath)s",
            "--progress-template", "download:[P]%(progress._percent)s|%(progress._speed_str)s|%(progress._eta_str)s",
            "--progress-template", "postprocess:[PP]%(progress.postprocessor)s",
        };
        args.AddRange(Tools.JsRuntimeArgs());
        args.AddRange(FormatArgs());

        if (SectionCheck.IsChecked == true)
        {
            if (!TimeUtil.TryParse(SecStart.Text, out var s, _videoDuration) ||
                !TimeUtil.TryParse(SecEnd.Text, out var en, _videoDuration) || en <= s)
            {
                SetDlStatus("구간 시간을 확인해 주세요. (끝이 시작보다 커야 해요)", true);
                return;
            }
            args.AddRange(["--download-sections", $"*{TimeUtil.Inv(s)}-{TimeUtil.Inv(en)}", "--force-keyframes-at-cuts",
                           "-o", $"%(title).150B ({TimeUtil.Stamp(s)}-{TimeUtil.Stamp(en)}).%(ext)s"]);
        }
        else
        {
            args.AddRange(["-o", "%(title).150B.%(ext)s"]);
        }
        args.AddRange(["--", url]);

        _dlCts = new CancellationTokenSource();
        DownloadBtn.IsEnabled = false;
        CancelDlBtn.Visibility = Visibility.Visible;
        DlProgress.IsIndeterminate = true;
        DlProgress.Value = 0;
        SetDlStatus("영상 정보 가져오는 중…");
        DlLog.Clear();
        string? lastFile = null;

        void OnLine(string line) => Dispatcher.BeginInvoke(() =>
        {
            if (line.StartsWith("[P]"))
            {
                var p = line[3..].Split('|');
                DlProgress.IsIndeterminate = false;
                if (double.TryParse(p[0], NumberStyles.Float, CultureInfo.InvariantCulture, out var pct))
                    DlProgress.Value = pct;
                var speed = p.Length > 1 ? p[1].Trim() : "";
                var eta = p.Length > 2 ? p[2].Trim() : "";
                SetDlStatus($"다운로드 중 {DlProgress.Value:0}%   ·   {speed}   ·   {eta} 남음");
            }
            else if (line.StartsWith("[PP]"))
            {
                DlProgress.IsIndeterminate = true;
                SetDlStatus("마무리하는 중…");
            }
            else if (line.StartsWith("[FILE]"))
            {
                lastFile = line[6..].Trim();
                Log("저장됨: " + lastFile);
            }
            else Log(line);
        });

        try
        {
            var code = await ProcessRunner.RunAsync(Tools.YtDlp, args, OnLine, OnLine, _dlCts.Token);
            DlProgress.IsIndeterminate = false;
            if (code == 0)
            {
                DlProgress.Value = 100;
                SetDlStatus("완료!" + (lastFile != null ? "  " + Path.GetFileName(lastFile) : ""));
                if (_settings.OpenAfterDownload && lastFile != null && File.Exists(lastFile))
                    await LoadFile(lastFile);
            }
            else
            {
                SetDlStatus("다운로드에 실패했어요. [로그 보기]에서 이유를 확인하거나, 설정에서 yt-dlp를 업데이트해 보세요.", true);
            }
        }
        catch (OperationCanceledException)
        {
            DlProgress.IsIndeterminate = false;
            SetDlStatus("취소했어요.");
        }
        catch (Exception ex)
        {
            DlProgress.IsIndeterminate = false;
            SetDlStatus("오류: " + ex.Message, true);
        }
        finally
        {
            DownloadBtn.IsEnabled = true;
            CancelDlBtn.Visibility = Visibility.Collapsed;
        }
    }

    void CancelDl_Click(object sender, RoutedEventArgs e) => _dlCts?.Cancel();

    // ───────────────────────── 자르기: 파일 / 플레이어 ─────────────────────────

    void OpenFile_Click(object sender, RoutedEventArgs e)
    {
        var dlg = new OpenFileDialog
        {
            Filter = "영상/음악 파일|*.mp4;*.mkv;*.webm;*.mov;*.avi;*.m4a;*.mp3;*.wav|모든 파일|*.*",
        };
        if (Directory.Exists(_settings.SaveFolder)) dlg.InitialDirectory = _settings.SaveFolder;
        if (dlg.ShowDialog(this) == true) _ = LoadFile(dlg.FileName);
    }

    void Video_Drop(object sender, DragEventArgs e)
    {
        if (e.Data.GetData(DataFormats.FileDrop) is string[] { Length: > 0 } files) _ = LoadFile(files[0]);
    }

    void ShowHint(string icon, string text, bool button)
    {
        DropIcon.Text = icon;
        DropText.Text = text;
        DropOpenBtn.Visibility = button ? Visibility.Visible : Visibility.Collapsed;
        DropHint.Visibility = Visibility.Visible;
    }

    async Task LoadFile(string path)
    {
        Pause();
        NavCut.IsChecked = true;
        _currentFile = path;
        _duration = _start = _end = 0;
        _previewStopAt = null;
        FileLabel.Text = Path.GetFileName(path);
        DropHint.Visibility = Visibility.Collapsed;
        CutProgressPanel.Visibility = Visibility.Collapsed;
        UpdateRangeUi();

        Player.IsMuted = true;
        Player.Source = new Uri(path);
        Player.Play();   // 첫 화면을 띄우려고 열었다가 MediaOpened에서 바로 멈춤

        // 미리보기가 안 되는 코덱이어도 자를 수 있게 ffprobe로 길이를 따로 구함
        var d = await Tools.ProbeDurationAsync(path);
        if (_currentFile == path && d > 0 && _duration == 0) SetDuration(d);
    }

    void SetDuration(double d)
    {
        _duration = d;
        _start = 0;
        _end = d;
        UpdateRangeUi();
    }

    void Player_MediaOpened(object sender, RoutedEventArgs e)
    {
        Player.Pause();
        Player.Position = TimeSpan.Zero;
        Player.IsMuted = false;
        if (_duration == 0 && Player.NaturalDuration.HasTimeSpan) SetDuration(Player.NaturalDuration.TimeSpan.TotalSeconds);
        if (!Player.HasVideo) ShowHint("", "오디오 파일", false);
    }

    void Player_MediaEnded(object sender, RoutedEventArgs e) => Pause();

    void Player_MediaFailed(object sender, ExceptionRoutedEventArgs e) =>
        ShowHint("", "이 영상은 미리보기가 안 되는 코덱이에요 (VP9/AV1).\n아래 바로 구간을 정하면 자르기는 돼요. " +
                           "미리보기가 필요하면 1080p로 받아보세요.", false);

    void VideoHost_SizeChanged(object sender, SizeChangedEventArgs e) =>
        VideoHost.Clip = new RectangleGeometry(new Rect(e.NewSize), 14, 14);

    void VideoHost_Click(object sender, MouseButtonEventArgs e)
    {
        if (_currentFile != null) PlayPause_Click(sender, e);
    }

    void Timer_Tick(object? sender, EventArgs e)
    {
        if (_currentFile == null) return;
        var pos = _drag == DragMode.Seek ? _dragPos : Player.Position.TotalSeconds;
        TimeLabel.Text = $"{TimeUtil.Fmt(pos)} / {TimeUtil.Fmt(_duration)}";
        Canvas.SetLeft(Playhead, X(pos) - Playhead.Width / 2);
        if (_previewStopAt is double stop && pos >= stop)
        {
            Pause();
            _previewStopAt = null;
        }
    }

    void Play()
    {
        if (_currentFile == null) return;
        Player.Play();
        _playing = true;
        PlayIcon.Text = "";
        PlayIcon.Margin = new Thickness(0);
    }

    void Pause()
    {
        Player.Pause();
        _playing = false;
        PlayIcon.Text = "";
        PlayIcon.Margin = new Thickness(2, 0, 0, 0);
    }

    void SeekTo(double t)
    {
        if (_currentFile == null) return;
        Player.Position = TimeSpan.FromSeconds(Math.Clamp(t, 0, Math.Max(_duration, 0)));
    }

    void PlayPause_Click(object sender, RoutedEventArgs e)
    {
        _previewStopAt = null;
        if (_playing) Pause(); else Play();
    }

    void Back5_Click(object sender, RoutedEventArgs e) => SeekTo(Player.Position.TotalSeconds - 5);
    void Fwd5_Click(object sender, RoutedEventArgs e) => SeekTo(Player.Position.TotalSeconds + 5);

    // ───────────────────────── 자르기: 타임라인 ─────────────────────────

    double Gap => Math.Min(1, _duration / 2);

    double X(double t) => _duration > 0 ? t / _duration * Timeline.ActualWidth : 0;

    void UpdateRangeUi()
    {
        if (!StartBox.IsKeyboardFocused) StartBox.Text = TimeUtil.Fmt(_start);
        if (!EndBox.IsKeyboardFocused) EndBox.Text = TimeUtil.Fmt(_end);
        LenLabel.Text = "길이 " + TimeUtil.Fmt(_end - _start);
        UpdateTimeline();
    }

    void UpdateTimeline()
    {
        TimelineCanvas.Visibility = _duration > 0 ? Visibility.Visible : Visibility.Hidden;
        double x1 = X(_start), x2 = X(_end);
        Canvas.SetLeft(RangeFill, x1);
        RangeFill.Width = Math.Max(0, x2 - x1);
        Canvas.SetLeft(StartHandle, x1 - StartHandle.Width);
        Canvas.SetLeft(EndHandle, x2);
        Canvas.SetLeft(Playhead, X(Player.Position.TotalSeconds) - Playhead.Width / 2);
    }

    void Timeline_SizeChanged(object sender, SizeChangedEventArgs e) => UpdateTimeline();

    void Timeline_MouseDown(object sender, MouseButtonEventArgs e)
    {
        if (_duration <= 0) return;
        _drag = e.OriginalSource == StartHandle ? DragMode.Start
              : e.OriginalSource == EndHandle ? DragMode.End
              : DragMode.Seek;
        if (_drag == DragMode.Seek) _previewStopAt = null;
        Timeline.CaptureMouse();
        DragTo(e.GetPosition(Timeline).X);
        e.Handled = true;
    }

    void Timeline_MouseMove(object sender, MouseEventArgs e)
    {
        if (_drag != DragMode.None && e.LeftButton == MouseButtonState.Pressed) DragTo(e.GetPosition(Timeline).X);
    }

    void Timeline_MouseUp(object sender, MouseButtonEventArgs e)
    {
        _drag = DragMode.None;
        Timeline.ReleaseMouseCapture();
    }

    void DragTo(double x)
    {
        var t = Math.Clamp(x / Math.Max(1, Timeline.ActualWidth) * _duration, 0, _duration);
        switch (_drag)
        {
            case DragMode.Start:
                _start = Math.Clamp(Math.Round(t), 0, Math.Max(0, _end - Gap));
                SeekTo(_start);
                UpdateRangeUi();
                break;
            case DragMode.End:
                _end = Math.Clamp(Math.Round(t), _start + Gap, _duration);
                SeekTo(_end);
                UpdateRangeUi();
                break;
            case DragMode.Seek:
                _dragPos = t;
                SeekTo(t);
                Timer_Tick(null, EventArgs.Empty);
                break;
        }
    }

    void SetStart_Click(object sender, RoutedEventArgs e)
    {
        if (_duration <= 0) return;
        _start = Math.Clamp(Math.Round(Player.Position.TotalSeconds), 0, _duration);
        if (_end - _start < Gap) _end = _duration;
        if (_end - _start < Gap) _start = Math.Max(0, _end - Gap);
        UpdateRangeUi();
    }

    void SetEnd_Click(object sender, RoutedEventArgs e)
    {
        if (_duration <= 0) return;
        _end = Math.Clamp(Math.Round(Player.Position.TotalSeconds), 0, _duration);
        if (_end - _start < Gap) _start = 0;
        if (_end - _start < Gap) _end = Math.Min(_duration, _start + Gap);
        UpdateRangeUi();
    }

    void RangeBox_LostFocus(object sender, KeyboardFocusChangedEventArgs e)
    {
        if (TimeUtil.TryParse(StartBox.Text, out var s, _duration) && TimeUtil.TryParse(EndBox.Text, out var en, _duration))
        {
            s = Math.Clamp(s, 0, _duration);
            en = Math.Clamp(en, 0, _duration);
            if (en - s >= Gap) { _start = s; _end = en; }
        }
        UpdateRangeUi();   // 잘못 입력했으면 원래 값으로 되돌림
    }

    void PreviewRange_Click(object sender, RoutedEventArgs e)
    {
        if (_currentFile == null || _duration <= 0) return;
        SeekTo(_start);
        Play();
        _previewStopAt = _end;
    }

    void Window_PreviewKeyDown(object sender, KeyEventArgs e)
    {
        if (Keyboard.FocusedElement is TextBox box)
        {
            if (e.Key == Key.Enter && (box == StartBox || box == EndBox))
            {
                Keyboard.ClearFocus();
                e.Handled = true;
            }
            return;
        }
        if (CutPage.Visibility != Visibility.Visible || _currentFile == null) return;
        var step = Keyboard.Modifiers.HasFlag(ModifierKeys.Shift) ? 5 : 1;
        switch (e.Key)
        {
            case Key.Space: PlayPause_Click(this, e); break;
            case Key.I: SetStart_Click(this, e); break;
            case Key.O: SetEnd_Click(this, e); break;
            case Key.Left: SeekTo(Player.Position.TotalSeconds - step); break;
            case Key.Right: SeekTo(Player.Position.TotalSeconds + step); break;
            default: return;
        }
        e.Handled = true;
    }

    // ───────────────────────── 자르기: 저장 ─────────────────────────

    void CutMode_Checked(object sender, RoutedEventArgs e)
    {
        _settings.CutMode = Array.IndexOf(CutRadios, sender);
        _settings.Save();
    }

    static string UniquePath(string folder, string name, string ext)
    {
        var path = Path.Combine(folder, name + ext);
        for (var i = 2; File.Exists(path); i++) path = Path.Combine(folder, $"{name} {i}{ext}");
        return path;
    }

    async void Cut_Click(object sender, RoutedEventArgs e)
    {
        CutProgressPanel.Visibility = Visibility.Visible;
        ShowCutBtn.Visibility = Visibility.Collapsed;
        CutProgress.Value = 0;
        if (_currentFile == null || _duration <= 0) { CutStatus.Text = "먼저 영상을 열어 주세요."; return; }

        var src = _currentFile;
        var mp3 = _settings.CutMode == 2;
        var accurate = _settings.CutMode == 1;
        double s = _start, dur = _end - _start;

        var ext = Path.GetExtension(src).ToLowerInvariant();
        if (mp3) ext = ".mp3";
        else if (accurate && ext is not (".mp4" or ".mkv" or ".mov")) ext = ".mp4";

        Directory.CreateDirectory(_settings.SaveFolder);
        var output = UniquePath(_settings.SaveFolder,
            $"{Path.GetFileNameWithoutExtension(src)} ({TimeUtil.Stamp(_start)}-{TimeUtil.Stamp(_end)})", ext);

        Pause();
        var args = new List<string> { "-hide_banner", "-y", "-ss", TimeUtil.Inv(s), "-i", src, "-t", TimeUtil.Inv(dur) };
        if (mp3)
            args.AddRange(["-vn", "-c:a", "libmp3lame", "-q:a", "0"]);
        else if (accurate)
            args.AddRange(["-c:v", "libx264", "-crf", "18", "-preset", "veryfast", "-c:a", "aac", "-b:a", "192k"]);
        else
            args.AddRange(["-c", "copy", "-avoid_negative_ts", "make_zero"]);
        if (!mp3 && ext is ".mp4" or ".mov") args.AddRange(["-movflags", "+faststart"]);
        args.AddRange(["-progress", "pipe:1", "-nostats", output]);

        _cutCts = new CancellationTokenSource();
        CutBtn.IsEnabled = false;
        CancelCutBtn.Visibility = Visibility.Visible;
        CutStatus.Text = "자르는 중…";
        var errors = new Queue<string>();

        void OnOut(string line)
        {
            if (!line.StartsWith("out_time_us=") || !long.TryParse(line[12..], out var us)) return;
            var pct = Math.Clamp(us / 1e6 / dur * 100, 0, 100);
            Dispatcher.BeginInvoke(() => { CutProgress.Value = pct; CutStatus.Text = $"자르는 중… {pct:0}%"; });
        }
        void OnErr(string line)
        {
            lock (errors) { errors.Enqueue(line); if (errors.Count > 6) errors.Dequeue(); }
        }

        try
        {
            var code = await ProcessRunner.RunAsync(Tools.Ffmpeg, args, OnOut, OnErr, _cutCts.Token);
            if (code == 0)
            {
                CutProgress.Value = 100;
                CutStatus.Text = "저장했어요 · " + Path.GetFileName(output);
                _lastCut = output;
                ShowCutBtn.Visibility = Visibility.Visible;
            }
            else
            {
                CutStatus.Text = "실패: " + string.Join(" / ", errors.TakeLast(2));
                try { File.Delete(output); } catch { }
            }
        }
        catch (OperationCanceledException)
        {
            CutStatus.Text = "취소했어요.";
            try { File.Delete(output); } catch { }
        }
        catch (Exception ex) { CutStatus.Text = "오류: " + ex.Message; }
        finally
        {
            CutBtn.IsEnabled = true;
            CancelCutBtn.Visibility = Visibility.Collapsed;
        }
    }

    void CancelCut_Click(object sender, RoutedEventArgs e) => _cutCts?.Cancel();

    void ShowCut_Click(object sender, RoutedEventArgs e)
    {
        if (_lastCut != null && File.Exists(_lastCut)) OpenInExplorer($"/select,\"{_lastCut}\"");
    }
}
