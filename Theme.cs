using System.Windows;
using System.Windows.Media;

namespace YTCutter;

// 화면 색은 모두 DynamicResource로 참조하므로, 여기서 리소스만 바꾸면 바로 반영됨
public static class Theme
{
    static readonly Dictionary<string, string> Light = new()
    {
        ["Bg"] = "#F9F9F9",
        ["Sidebar"] = "#FFFFFF",
        ["Surface"] = "#FFFFFF",
        ["Surface2"] = "#F2F2F2",
        ["Hover"] = "#E5E5E5",
        ["Line"] = "#E5E5E5",
        ["Text"] = "#0F0F0F",
        ["Muted"] = "#606060",
        ["Faint"] = "#909090",
        ["Placeholder"] = "#A0A0A0",
        ["Accent"] = "#FF0000",
        ["AccentHover"] = "#E00000",
        ["AccentSoft"] = "#14FF0000",
        ["Knob"] = "#FFFFFF",
        ["ScrollThumb"] = "#C4C4C4",
        ["Overlay"] = "#F0F9F9F9",
        ["Playhead"] = "#0F0F0F",
    };

    static readonly Dictionary<string, string> Dark = new()
    {
        ["Bg"] = "#0E0E10",
        ["Sidebar"] = "#141417",
        ["Surface"] = "#1A1A1E",
        ["Surface2"] = "#24242A",
        ["Hover"] = "#2E2E36",
        ["Line"] = "#2C2C33",
        ["Text"] = "#EDEDF0",
        ["Muted"] = "#9A9AA5",
        ["Faint"] = "#6A6A75",
        ["Placeholder"] = "#5C5C66",
        ["Accent"] = "#FF4D4D",
        ["AccentHover"] = "#FF6B6B",
        ["AccentSoft"] = "#33FF4D4D",
        ["Knob"] = "#C8C8D0",
        ["ScrollThumb"] = "#44444C",
        ["Overlay"] = "#F00E0E10",
        ["Playhead"] = "#FFFFFF",
    };

    public static void Apply(bool dark)
    {
        var res = Application.Current.Resources;
        foreach (var (key, hex) in dark ? Dark : Light)
        {
            var brush = new SolidColorBrush((Color)ColorConverter.ConvertFromString(hex));
            brush.Freeze();
            res[key] = brush;
        }
    }
}
