using System.Diagnostics;

namespace Islet.Mac
{
    /// <summary>Reads Windows BMP files, which is what macOS's own image tool (sips) can turn any picture into.</summary>
    public static class BmpDecoder
    {
        public static CoverImage? Decode(byte[] file)
        {
            try
            {
                if (file.Length < 54 || file[0] != 'B' || file[1] != 'M')
                    return null;

                int offset = BitConverter.ToInt32(file, 10);
                int headerSize = BitConverter.ToInt32(file, 14);
                int width = BitConverter.ToInt32(file, 18);
                int rawHeight = BitConverter.ToInt32(file, 22);
                int bits = BitConverter.ToInt16(file, 28);
                int compression = BitConverter.ToInt32(file, 30);

                bool topDown = rawHeight < 0;
                int height = Math.Abs(rawHeight);

                if (headerSize < 40 || width <= 0 || height <= 0 || width > 16384 || height > 16384)
                    return null;

                if (bits != 24 && bits != 32)
                    return null;

                // Channel positions: plain RGB files are blue, green, red; "bitfields" files say where each is
                uint rMask = 0x00FF0000, gMask = 0x0000FF00, bMask = 0x000000FF, aMask = 0xFF000000;
                bool hasAlpha = false;

                if (bits == 32 && compression == 3 && file.Length >= 70)
                {
                    rMask = BitConverter.ToUInt32(file, 54);
                    gMask = BitConverter.ToUInt32(file, 58);
                    bMask = BitConverter.ToUInt32(file, 62);
                    aMask = headerSize >= 56 ? BitConverter.ToUInt32(file, 66) : 0;
                    hasAlpha = aMask != 0;
                }
                else if (compression != 0)
                {
                    return null;
                }

                int bytesPerPixel = bits / 8;
                int stride = (width * bytesPerPixel + 3) / 4 * 4;

                if (offset < 0 || offset + (long)stride * height > file.Length)
                    return null;

                var pixels = new byte[width * height * 4];

                for (int y = 0; y < height; y++)
                {
                    int sourceRow = offset + (topDown ? y : height - 1 - y) * stride;

                    for (int x = 0; x < width; x++)
                    {
                        int s = sourceRow + x * bytesPerPixel, d = (y * width + x) * 4;

                        if (bits == 24)
                        {
                            pixels[d] = file[s];
                            pixels[d + 1] = file[s + 1];
                            pixels[d + 2] = file[s + 2];
                            pixels[d + 3] = 255;
                        }
                        else
                        {
                            uint value = BitConverter.ToUInt32(file, s);
                            pixels[d] = Channel(value, bMask);
                            pixels[d + 1] = Channel(value, gMask);
                            pixels[d + 2] = Channel(value, rMask);
                            pixels[d + 3] = hasAlpha ? Channel(value, aMask) : (byte)255;
                        }
                    }
                }

                return new CoverImage(width, height, pixels);
            }
            catch
            {
                return null;
            }
        }

        static byte Channel(uint value, uint mask)
        {
            if (mask == 0)
                return 0;

            int shift = System.Numerics.BitOperations.TrailingZeroCount(mask);
            uint max = mask >> shift;
            uint part = (value & mask) >> shift;
            return (byte)(part * 255 / max);
        }
    }

    /// <summary>
    /// Turns downloaded JPEG and PNG covers into pixels with macOS's own sips tool, which every Mac has,
    /// so the app needs no image library for it.
    /// </summary>
    public static class SipsDecoder
    {
        public static void Install()
        {
            if (OperatingSystem.IsMacOS())
                CoverImage.Decoder = Decode;
        }

        public static CoverImage? Decode(byte[] encoded)
        {
            string folder = Path.Combine(Path.GetTempPath(), "islet-" + Guid.NewGuid().ToString("N"));

            try
            {
                Directory.CreateDirectory(folder);
                string input = Path.Combine(folder, "in");
                string output = Path.Combine(folder, "out.bmp");
                File.WriteAllBytes(input, encoded);

                var info = new ProcessStartInfo("/usr/bin/sips")
                {
                    RedirectStandardOutput = true,
                    RedirectStandardError = true,
                    UseShellExecute = false,
                    CreateNoWindow = true
                };

                foreach (var a in new[] { "-s", "format", "bmp", input, "--out", output })
                    info.ArgumentList.Add(a);

                using var process = Process.Start(info);

                if (process == null)
                    return null;

                process.StandardOutput.ReadToEnd();
                process.StandardError.ReadToEnd();

                if (!process.WaitForExit(8000))
                {
                    try { process.Kill(); } catch { }
                    return null;
                }

                return process.ExitCode == 0 && File.Exists(output) ? BmpDecoder.Decode(File.ReadAllBytes(output)) : null;
            }
            catch
            {
                return null;
            }
            finally
            {
                try { Directory.Delete(folder, true); } catch { }
            }
        }
    }
}
