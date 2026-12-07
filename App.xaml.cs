using System.Windows;

namespace YTCutter;

public partial class App : Application
{
    protected override void OnStartup(StartupEventArgs e)
    {
        Theme.Apply(AppSettings.Load().DarkTheme);
        base.OnStartup(e);
    }
}
