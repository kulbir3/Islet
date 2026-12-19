using System.IO.Compression;

namespace Islet
{
    /// <summary>
    /// A picture as plain pixels (BGRA, 4 bytes each). Stands in for WPF's BitmapSource so cover art
    /// can be judged, scaled and saved on any platform. Turning a downloaded JPEG or PNG into pixels
    /// is the platform's job: set <see cref="Decoder"/> once at start-up.
    /// </summary>
    public sealed class CoverImage
    {
        public CoverImage(int width, int height, byte[] bgra)
        {
            if (width <= 0 || height <= 0 || bgra.Length < width * height * 4)
                throw new ArgumentException("The pixels don't fit the size.");

            PixelWidth = width;
            PixelHeight = height;
            Bgra = bgra;
        }

        public int PixelWidth { get; }
        public int PixelHeight { get; }

        /// <summary>Four bytes a pixel, blue first, a row after another with no padding.</summary>
        public byte[] Bgra { get; }

        /// <summary>Turns the bytes of an image file into pixels. Set by the app to what the platform can read.</summary>
        public static Func<byte[], CoverImage?>? Decoder { get; set; }

        public static CoverImage? Decode(byte[] encoded)
        {
            try
            {
                return Decoder?.Invoke(encoded);
            }
            catch
            {
                return null;
            }
        }

        public void CopyPixels(byte[] destination, int stride, int offset)
        {
            for (int y = 0; y < PixelHeight; y++)
                Buffer.BlockCopy(Bgra, y * PixelWidth * 4, destination, offset + y * stride, PixelWidth * 4);
        }

        /// <summary>A smaller copy, each new pixel the average of the ones it covers. A scale of 1 or more returns the image itself.</summary>
        public CoverImage Scaled(double scale)
        {
            if (scale >= 1)
                return this;

            int w = Math.Max(1, (int)Math.Round(PixelWidth * scale));
            int h = Math.Max(1, (int)Math.Round(PixelHeight * scale));
            var result = new byte[w * h * 4];

            for (int y = 0; y < h; y++)
            {
                int y0 = y * PixelHeight / h;
                int y1 = Math.Max(y0 + 1, (y + 1) * PixelHeight / h);

                for (int x = 0; x < w; x++)
                {
                    int x0 = x * PixelWidth / w;
                    int x1 = Math.Max(x0 + 1, (x + 1) * PixelWidth / w);
                    long b = 0, g = 0, r = 0, a = 0;
                    int count = 0;

                    for (int sy = y0; sy < y1; sy++)
                        for (int sx = x0; sx < x1; sx++)
                        {
                            int i = (sy * PixelWidth + sx) * 4;
                            b += Bgra[i];
                            g += Bgra[i + 1];
                            r += Bgra[i + 2];
                            a += Bgra[i + 3];
                            count++;
                        }

                    int o = (y * w + x) * 4;
                    result[o] = (byte)(b / count);
                    result[o + 1] = (byte)(g / count);
                    result[o + 2] = (byte)(r / count);
                    result[o + 3] = (byte)(a / count);
                }
            }

            return new CoverImage(w, h, result);
        }

        /// <summary>The picture as a PNG file, which every platform can open.</summary>
        public byte[] ToPng()
        {
            using var file = new MemoryStream();
            file.Write(new byte[] { 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A });

            var header = new byte[13];
            WriteInt(header, 0, PixelWidth);
            WriteInt(header, 4, PixelHeight);
            header[8] = 8;   // bits a channel
            header[9] = 6;   // red, green, blue and alpha
            WriteChunk(file, "IHDR", header);

            // Every row starts with a filter byte, here "none"
            var raw = new byte[(PixelWidth * 4 + 1) * PixelHeight];

            for (int y = 0; y < PixelHeight; y++)
            {
                int row = y * (PixelWidth * 4 + 1);

                for (int x = 0; x < PixelWidth; x++)
                {
                    int s = (y * PixelWidth + x) * 4, d = row + 1 + x * 4;
                    raw[d] = Bgra[s + 2];
                    raw[d + 1] = Bgra[s + 1];
                    raw[d + 2] = Bgra[s];
                    raw[d + 3] = Bgra[s + 3];
                }
            }

            using (var packed = new MemoryStream())
            {
                using (var zlib = new ZLibStream(packed, CompressionLevel.Optimal, leaveOpen: true))
                    zlib.Write(raw);

                WriteChunk(file, "IDAT", packed.ToArray());
            }

            WriteChunk(file, "IEND", Array.Empty<byte>());
            return file.ToArray();
        }

        static void WriteInt(byte[] buffer, int at, int value)
        {
            buffer[at] = (byte)(value >> 24);
            buffer[at + 1] = (byte)(value >> 16);
            buffer[at + 2] = (byte)(value >> 8);
            buffer[at + 3] = (byte)value;
        }

        static void WriteChunk(Stream stream, string type, byte[] data)
        {
            var length = new byte[4];
            WriteInt(length, 0, data.Length);
            stream.Write(length);

            var body = new byte[4 + data.Length];
            for (int i = 0; i < 4; i++)
                body[i] = (byte)type[i];
            Buffer.BlockCopy(data, 0, body, 4, data.Length);
            stream.Write(body);

            var crc = new byte[4];
            WriteInt(crc, 0, (int)Crc32(body));
            stream.Write(crc);
        }

        static readonly uint[] CrcTable = Enumerable.Range(0, 256).Select(n =>
        {
            uint c = (uint)n;
            for (int k = 0; k < 8; k++)
                c = (c & 1) != 0 ? 0xEDB88320 ^ (c >> 1) : c >> 1;
            return c;
        }).ToArray();

        static uint Crc32(byte[] bytes)
        {
            uint crc = 0xFFFFFFFF;
            foreach (byte b in bytes)
                crc = CrcTable[(crc ^ b) & 0xFF] ^ (crc >> 8);
            return crc ^ 0xFFFFFFFF;
        }
    }
}
