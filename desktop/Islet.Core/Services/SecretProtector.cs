using System.Security.Cryptography;

namespace Islet
{
    /// <summary>
    /// Locks small secrets (Spotify's refresh token, the saved clipboard history) so they are
    /// useless if the file is copied away. Windows used DPAPI for this; here the lock is AES-GCM
    /// and the key comes from <see cref="KeyProvider"/>. The macOS app points that at the Keychain;
    /// the default keeps a key file that only this user can read.
    /// </summary>
    public static class SecretProtector
    {
        const byte Version = 1;

        /// <summary>Gives the 32-byte key. Replace it to keep the key somewhere safer, before the first use.</summary>
        public static Func<byte[]> KeyProvider { get; set; } = KeyFromFile;

        static byte[]? key;

        static byte[] Key => key ??= KeyProvider();

        public static byte[] Protect(byte[] plain)
        {
            var nonce = RandomNumberGenerator.GetBytes(12);
            var cipher = new byte[plain.Length];
            var tag = new byte[16];

            using (var aes = new AesGcm(Key, 16))
                aes.Encrypt(nonce, plain, cipher, tag);

            var result = new byte[1 + 12 + 16 + cipher.Length];
            result[0] = Version;
            nonce.CopyTo(result, 1);
            tag.CopyTo(result, 13);
            cipher.CopyTo(result, 29);
            return result;
        }

        /// <summary>The secret back, or an exception if the data was changed or locked with another key.</summary>
        public static byte[] Unprotect(byte[] locked)
        {
            if (locked.Length < 29 || locked[0] != Version)
                throw new CryptographicException("Not something Islet locked.");

            var plain = new byte[locked.Length - 29];

            using (var aes = new AesGcm(Key, 16))
                aes.Decrypt(locked.AsSpan(1, 12), locked.AsSpan(29), locked.AsSpan(13, 16), plain);

            return plain;
        }

        static byte[] KeyFromFile()
        {
            string folder = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Islet");
            string file = Path.Combine(folder, "secret.key");

            if (File.Exists(file))
            {
                var existing = File.ReadAllBytes(file);

                if (existing.Length == 32)
                    return existing;
            }

            Directory.CreateDirectory(folder);
            var fresh = RandomNumberGenerator.GetBytes(32);
            File.WriteAllBytes(file, fresh);

            if (!OperatingSystem.IsWindows())
                File.SetUnixFileMode(file, UnixFileMode.UserRead | UnixFileMode.UserWrite);

            return fresh;
        }
    }
}
