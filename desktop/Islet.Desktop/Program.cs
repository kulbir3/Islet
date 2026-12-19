using Avalonia;

namespace IsletDesktop;

static class Program
{
    [STAThread]
    public static int Main(string[] args)
    {
        // .NET keeps settings in ~/.config on a Mac; Mac apps keep theirs in Application Support
        if (OperatingSystem.IsMacOS() && string.IsNullOrEmpty(Environment.GetEnvironmentVariable("ISLET_DATA")))
        {
            string home = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
            Environment.SetEnvironmentVariable("ISLET_DATA", Path.Combine(home, "Library", "Application Support", "Islet"));
        }

        MacNative.HideFromDock();
        Keychain.Install();
        SipsDecoder.Install();

        return BuildApp().StartWithClassicDesktopLifetime(args);
    }

    public static AppBuilder BuildApp() => AppBuilder.Configure<App>().UsePlatformDetect();
}
