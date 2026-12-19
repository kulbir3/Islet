using System.Diagnostics;
using System.Security.Cryptography;

namespace Islet.Mac
{
    /// <summary>The Mac's output volume, 0 to 1, and the few other system things the island reads or sets.</summary>
    public static class MacVolume
    {
        public static async Task<float?> GetAsync()
        {
            var text = await OsaScript.RunAsync("output volume of (get volume settings)");
            return int.TryParse(text?.Trim(), out int percent) ? Math.Clamp(percent, 0, 100) / 100f : null;
        }

        public static Task SetAsync(float level) =>
            OsaScript.RunAsync($"set volume output volume {(int)Math.Round(Math.Clamp(level, 0f, 1f) * 100)}");
    }

    /// <summary>Keeps the key that locks Islet's saved secrets in the login keychain, in place of a key file.</summary>
    public static class Keychain
    {
        const string Tool = "/usr/bin/security";
        const string Service = "com.islet.desktop";
        const string Account = "secret-key";

        /// <summary>Points <see cref="SecretProtector"/> at the keychain. If the keychain can't be used, its key file stays in charge.</summary>
        public static void Install()
        {
            if (!OperatingSystem.IsMacOS())
                return;

            var fallback = SecretProtector.KeyProvider;
            SecretProtector.KeyProvider = () => KeyOrNull() ?? fallback();
        }

        static byte[]? KeyOrNull()
        {
            try
            {
                var existing = Run("find-generic-password", "-s", Service, "-a", Account, "-w");

                if (existing.ok && TryDecode(existing.output, out var key))
                    return key;

                var fresh = RandomNumberGenerator.GetBytes(32);
                var added = Run("add-generic-password", "-s", Service, "-a", Account, "-w", Convert.ToBase64String(fresh), "-U");
                return added.ok ? fresh : null;
            }
            catch
            {
                return null;
            }
        }

        internal static bool TryDecode(string text, out byte[] key)
        {
            key = Array.Empty<byte>();

            try
            {
                var bytes = Convert.FromBase64String(text.Trim());

                if (bytes.Length != 32)
                    return false;

                key = bytes;
                return true;
            }
            catch (FormatException)
            {
                return false;
            }
        }

        static (bool ok, string output) Run(params string[] args)
        {
            var info = new ProcessStartInfo(Tool)
            {
                RedirectStandardOutput = true,
                RedirectStandardError = true,
                UseShellExecute = false,
                CreateNoWindow = true
            };

            foreach (var a in args)
                info.ArgumentList.Add(a);

            using var process = Process.Start(info);

            if (process == null)
                return (false, "");

            string output = process.StandardOutput.ReadToEnd();
            process.StandardError.ReadToEnd();

            if (!process.WaitForExit(5000))
            {
                try { process.Kill(); } catch { }
                return (false, "");
            }

            return (process.ExitCode == 0, output);
        }
    }
}
