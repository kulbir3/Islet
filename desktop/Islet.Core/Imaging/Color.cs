namespace Islet
{
    /// <summary>An sRGB colour. Stands in for WPF's System.Windows.Media.Color so the logic that picks and mixes colours runs on any platform.</summary>
    public record struct Color(byte A, byte R, byte G, byte B)
    {
        public static Color FromRgb(byte r, byte g, byte b) => new(255, r, g, b);

        public static Color FromArgb(byte a, byte r, byte g, byte b) => new(a, r, g, b);
    }
}
