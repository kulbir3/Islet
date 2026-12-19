using System.IO.Compression;
using System.Security.Cryptography;
using Islet.Mac;

namespace Islet.Tests;

public class MacPlayerParsingTests
{
    [Fact]
    public void Spotify_reports_milliseconds_and_an_artwork_link()
    {
        var s = MacPlayers.Parse(PlayerApp.Spotify,
            "playing|||505|||Arctic Monkeys|||Favourite Worst Nightmare|||253000|||12.5|||http://i.scdn.co/image/abc");

        Assert.NotNull(s);
        Assert.True(s!.Playing);
        Assert.Equal("505", s.Title);
        Assert.Equal("Arctic Monkeys", s.Artist);
        Assert.Equal(TimeSpan.FromSeconds(253), s.Duration);
        Assert.Equal(TimeSpan.FromSeconds(12.5), s.Position);
        Assert.Equal("https://i.scdn.co/image/abc", s.ArtworkUrl!.ToString());
    }

    [Fact]
    public void Music_reports_seconds_and_has_no_artwork_link()
    {
        var s = MacPlayers.Parse(PlayerApp.Music, "paused|||Something|||The Beatles|||Abbey Road|||182.4|||30");

        Assert.NotNull(s);
        Assert.False(s!.Playing);
        Assert.Equal(TimeSpan.FromSeconds(182.4), s.Duration);
        Assert.Null(s.ArtworkUrl);
    }

    [Fact]
    public void Numbers_written_with_a_comma_still_count()
    {
        var s = MacPlayers.Parse(PlayerApp.Music, "playing|||A|||B|||C|||182,4|||12,5");

        Assert.Equal(TimeSpan.FromSeconds(182.4), s!.Duration);
        Assert.Equal(TimeSpan.FromSeconds(12.5), s.Position);
    }

    [Theory]
    [InlineData(null)]
    [InlineData("")]
    [InlineData("stopped")]
    [InlineData("playing|||only|||three")]
    public void Nothing_playing_or_an_answer_that_is_not_one_gives_nothing(string? raw) =>
        Assert.Null(MacPlayers.Parse(PlayerApp.Spotify, raw));

    [Fact]
    public void A_seek_command_uses_a_dot_whatever_the_language()
    {
        var old = System.Globalization.CultureInfo.CurrentCulture;
        System.Globalization.CultureInfo.CurrentCulture = new System.Globalization.CultureInfo("de-DE");

        try
        {
            Assert.Equal("set player position to 90.50", MacPlayers.SeekCommand(TimeSpan.FromSeconds(90.5)));
        }
        finally
        {
            System.Globalization.CultureInfo.CurrentCulture = old;
        }
    }

    [Fact]
    public void The_scripts_name_their_own_app()
    {
        Assert.Contains("application \"Spotify\"", MacPlayers.ReadScript(PlayerApp.Spotify));
        Assert.Contains("application \"Music\"", MacPlayers.ReadScript(PlayerApp.Music));
        Assert.Equal("tell application \"Music\" to next track", MacPlayers.CommandScript(PlayerApp.Music, "next track"));
    }
}

public class BmpDecoderTests
{
    static byte[] Bmp24(int width, int height, Func<int, int, (byte r, byte g, byte b)> colour)
    {
        int stride = (width * 3 + 3) / 4 * 4;
        var file = new byte[54 + stride * height];
        file[0] = (byte)'B'; file[1] = (byte)'M';
        BitConverter.GetBytes(file.Length).CopyTo(file, 2);
        BitConverter.GetBytes(54).CopyTo(file, 10);
        BitConverter.GetBytes(40).CopyTo(file, 14);
        BitConverter.GetBytes(width).CopyTo(file, 18);
        BitConverter.GetBytes(height).CopyTo(file, 22);   // positive: rows are stored bottom first
        BitConverter.GetBytes((short)1).CopyTo(file, 26);
        BitConverter.GetBytes((short)24).CopyTo(file, 28);

        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++)
            {
                var (r, g, b) = colour(x, y);
                int at = 54 + (height - 1 - y) * stride + x * 3;
                file[at] = b; file[at + 1] = g; file[at + 2] = r;
            }

        return file;
    }

    [Fact]
    public void Reads_a_24_bit_file_the_right_way_up()
    {
        // Top row red, bottom row blue; three columns so each row needs padding
        var image = BmpDecoder.Decode(Bmp24(3, 2, (x, y) => y == 0 ? ((byte)255, (byte)0, (byte)0) : ((byte)0, (byte)0, (byte)255)));

        Assert.NotNull(image);
        Assert.Equal(3, image!.PixelWidth);
        Assert.Equal(2, image.PixelHeight);

        // BGRA: the first pixel (top left) is red, the first of the second row is blue
        Assert.Equal(new byte[] { 0, 0, 255, 255 }, image.Bgra[..4]);
        Assert.Equal(new byte[] { 255, 0, 0, 255 }, image.Bgra[(3 * 4)..(3 * 4 + 4)]);
    }

    [Fact]
    public void Reads_a_32_bit_file_with_its_own_alpha()
    {
        var file = new byte[70 + 4];
        file[0] = (byte)'B'; file[1] = (byte)'M';
        BitConverter.GetBytes(70).CopyTo(file, 10);
        BitConverter.GetBytes(56).CopyTo(file, 14);
        BitConverter.GetBytes(1).CopyTo(file, 18);
        BitConverter.GetBytes(-1).CopyTo(file, 22);       // negative: top row first
        BitConverter.GetBytes((short)32).CopyTo(file, 28);
        BitConverter.GetBytes(3).CopyTo(file, 30);        // bitfields
        BitConverter.GetBytes(0x00FF0000u).CopyTo(file, 54);
        BitConverter.GetBytes(0x0000FF00u).CopyTo(file, 58);
        BitConverter.GetBytes(0x000000FFu).CopyTo(file, 62);
        BitConverter.GetBytes(0xFF000000u).CopyTo(file, 66);
        BitConverter.GetBytes(0x80FF8040u).CopyTo(file, 70);   // alpha 128, red 255, green 128, blue 64

        var image = BmpDecoder.Decode(file);

        Assert.NotNull(image);
        Assert.Equal(new byte[] { 0x40, 0x80, 0xFF, 0x80 }, image!.Bgra[..4]);
    }

    [Theory]
    [InlineData(0)]
    [InlineData(10)]
    [InlineData(60)]
    public void Something_that_is_not_a_bitmap_gives_nothing(int length) =>
        Assert.Null(BmpDecoder.Decode(new byte[length]));
}

public class CoverImageTests
{
    static CoverImage Solid(int w, int h, byte b, byte g, byte r)
    {
        var px = new byte[w * h * 4];

        for (int i = 0; i < px.Length; i += 4)
        {
            px[i] = b; px[i + 1] = g; px[i + 2] = r; px[i + 3] = 255;
        }

        return new CoverImage(w, h, px);
    }

    [Fact]
    public void Scaling_down_averages_what_it_covers()
    {
        var px = new byte[4 * 4];
        // Two pixels, black and white, side by side → one grey pixel
        px[0] = px[1] = px[2] = 0; px[3] = 255;
        px[4] = px[5] = px[6] = 200; px[7] = 255;
        var small = new CoverImage(2, 1, px).Scaled(0.5);

        Assert.Equal(1, small.PixelWidth);
        Assert.Equal(100, small.Bgra[0]);
    }

    [Fact]
    public void Scaling_up_or_by_one_returns_the_same_picture()
    {
        var image = Solid(4, 4, 1, 2, 3);
        Assert.Same(image, image.Scaled(1));
        Assert.Same(image, image.Scaled(2));
    }

    [Fact]
    public void A_png_has_the_right_header_and_all_its_pixels()
    {
        var image = Solid(5, 3, 10, 20, 30);
        var png = image.ToPng();

        Assert.Equal(new byte[] { 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A }, png[..8]);
        Assert.Equal("IHDR", System.Text.Encoding.ASCII.GetString(png, 12, 4));
        Assert.Equal(5, System.Buffers.Binary.BinaryPrimitives.ReadInt32BigEndian(png.AsSpan(16)));
        Assert.Equal(3, System.Buffers.Binary.BinaryPrimitives.ReadInt32BigEndian(png.AsSpan(20)));
        Assert.Equal("IEND", System.Text.Encoding.ASCII.GetString(png, png.Length - 8, 4));

        // Find the image data chunk and unpack it: a filter byte and 5 RGBA pixels for each of 3 rows
        int at = 8; byte[]? data = null;

        while (at < png.Length)
        {
            int length = System.Buffers.Binary.BinaryPrimitives.ReadInt32BigEndian(png.AsSpan(at));
            string type = System.Text.Encoding.ASCII.GetString(png, at + 4, 4);

            if (type == "IDAT")
                data = png[(at + 8)..(at + 8 + length)];

            at += 12 + length;
        }

        using var unpacked = new MemoryStream();
        using (var zlib = new ZLibStream(new MemoryStream(data!), CompressionMode.Decompress))
            zlib.CopyTo(unpacked);

        var raw = unpacked.ToArray();
        Assert.Equal(3 * (1 + 5 * 4), raw.Length);
        Assert.Equal(new byte[] { 0, 30, 20, 10, 255 }, raw[..5]);   // filter, then red, green, blue, alpha
    }

    [Fact]
    public void The_png_checksums_match()
    {
        var png = Solid(2, 2, 1, 2, 3).ToPng();
        int at = 8;

        while (at < png.Length)
        {
            int length = System.Buffers.Binary.BinaryPrimitives.ReadInt32BigEndian(png.AsSpan(at));
            uint stored = System.Buffers.Binary.BinaryPrimitives.ReadUInt32BigEndian(png.AsSpan(at + 8 + length));
            Assert.Equal(Crc(png.AsSpan(at + 4, 4 + length).ToArray()), stored);
            at += 12 + length;
        }
    }

    static uint Crc(byte[] bytes)
    {
        uint crc = 0xFFFFFFFF;

        foreach (byte b in bytes)
        {
            crc ^= b;
            for (int k = 0; k < 8; k++)
                crc = (crc & 1) != 0 ? 0xEDB88320 ^ (crc >> 1) : crc >> 1;
        }

        return crc ^ 0xFFFFFFFF;
    }

    [Fact]
    public void Pixels_that_do_not_fit_the_size_are_refused() =>
        Assert.Equal(typeof(ArgumentException), Record.TypeOf(() => new CoverImage(10, 10, new byte[8])));
}

public class SecretProtectorTests
{
    [Fact]
    public void A_locked_secret_opens_again_and_is_not_readable_as_it_is()
    {
        var secret = System.Text.Encoding.UTF8.GetBytes("refresh-token-123");
        var locked = SecretProtector.Protect(secret);

        Assert.False(locked.AsSpan().IndexOf(secret) >= 0);
        Assert.Equal(secret, SecretProtector.Unprotect(locked));
    }

    [Fact]
    public void A_changed_secret_is_refused()
    {
        var locked = SecretProtector.Protect(new byte[] { 1, 2, 3, 4 });
        locked[^1] ^= 1;

        Assert.Equal(typeof(AuthenticationTagMismatchException), Record.TypeOf(() => SecretProtector.Unprotect(locked)));
    }

    [Fact]
    public void Something_Islet_never_locked_is_refused() =>
        Assert.Equal(typeof(CryptographicException), Record.TypeOf(() => SecretProtector.Unprotect(new byte[40])));

    [Fact]
    public void The_same_secret_locks_differently_each_time() =>
        Assert.NotEqual(SecretProtector.Protect(new byte[] { 9 }), SecretProtector.Protect(new byte[] { 9 }));
}

public class KeychainTests
{
    [Fact]
    public void Only_a_32_byte_base64_key_is_accepted()
    {
        Assert.True(Keychain.TryDecode(Convert.ToBase64String(new byte[32]) + "\n", out var key));
        Assert.Equal(32, key.Length);
        Assert.False(Keychain.TryDecode(Convert.ToBase64String(new byte[16]), out _));
        Assert.False(Keychain.TryDecode("not base64!", out _));
    }
}

/// <summary>Finds out which exception something throws, without xunit's Assert.Throws.</summary>
static class Record
{
    public static Type? TypeOf(Action action)
    {
        try
        {
            action();
            return null;
        }
        catch (Exception e)
        {
            return e.GetType();
        }
    }
}
