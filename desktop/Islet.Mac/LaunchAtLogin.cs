using System.Security;

namespace Islet.Mac
{
    /// <summary>Starts Islet when you log in, by keeping a LaunchAgent file in your Library. Deleting the file turns it off.</summary>
    public static class LaunchAtLogin
    {
        public const string Label = "com.islet.desktop";

        public static string AgentPath(string? home = null) =>
            Path.Combine(home ?? Environment.GetFolderPath(Environment.SpecialFolder.UserProfile),
                "Library", "LaunchAgents", Label + ".plist");

        public static bool IsEnabled(string? home = null) => File.Exists(AgentPath(home));

        public static void Set(bool enabled, string executable, string? home = null)
        {
            string path = AgentPath(home);

            if (!enabled)
            {
                if (File.Exists(path))
                    File.Delete(path);

                return;
            }

            Directory.CreateDirectory(Path.GetDirectoryName(path)!);
            File.WriteAllText(path, Plist(executable));
        }

        public static string Plist(string executable) => $"""
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0">
            <dict>
                <key>Label</key>
                <string>{Label}</string>
                <key>ProgramArguments</key>
                <array>
                    <string>{SecurityElement.Escape(executable)}</string>
                </array>
                <key>RunAtLoad</key>
                <true/>
            </dict>
            </plist>
            """;
    }
}
