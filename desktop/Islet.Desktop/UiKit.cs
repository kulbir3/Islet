using System.Runtime.CompilerServices;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Media.Imaging;

namespace IsletDesktop;

/// <summary>Small helpers for building the island's views in code.</summary>
static class Ui
{
    public static readonly IBrush White = Brushes.White;
    public static readonly IBrush Dim = new SolidColorBrush(Color.FromArgb(165, 255, 255, 255));
    public static readonly IBrush Faint = new SolidColorBrush(Color.FromArgb(40, 255, 255, 255));
    public static readonly IBrush Chip = new SolidColorBrush(Color.FromArgb(34, 255, 255, 255));

    // Shapes for the transport buttons (24 x 24 grid)
    public const string PlayPath = "M8 5v14l11-7z";
    public const string PausePath = "M6 19h4V5H6v14zm8-14v14h4V5h-4z";
    public const string NextPath = "M6 18l8.5-6L6 6v12zM16 6v12h2V6h-2z";
    public const string PreviousPath = "M6 6h2v12H6zm3.5 6l8.5 6V6z";

    public static TextBlock Text(string text, double size = 13, FontWeight weight = FontWeight.Normal, IBrush? brush = null) =>
        new()
        {
            Text = text,
            FontSize = size,
            FontWeight = weight,
            Foreground = brush ?? White,
            TextTrimming = TextTrimming.CharacterEllipsis,
            VerticalAlignment = VerticalAlignment.Center
        };

    public static PathIcon Icon(string data, double size, IBrush? brush = null) =>
        new()
        {
            Data = Geometry.Parse(data),
            Width = size,
            Height = size,
            Foreground = brush ?? White
        };

    /// <summary>A rounded button-like label that runs <paramref name="click"/> when pressed.</summary>
    public static Border Button(string text, Action click, double height = 30, IBrush? background = null, IBrush? foreground = null, double size = 13)
    {
        var button = new Border
        {
            Height = height,
            MinWidth = 44,
            CornerRadius = new CornerRadius(height / 2),
            Background = background ?? Chip,
            Padding = new Thickness(14, 0),
            Cursor = new Avalonia.Input.Cursor(Avalonia.Input.StandardCursorType.Hand),
            Child = new TextBlock
            {
                Text = text,
                FontSize = size,
                FontWeight = FontWeight.Medium,
                Foreground = foreground ?? White,
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center
            }
        };
        button.Tapped += (_, _) => click();
        return button;
    }

    public static Border IconButton(string path, double size, Action click, double hit = 40)
    {
        var button = new Border
        {
            Width = hit,
            Height = 34,
            Background = Brushes.Transparent,
            Cursor = new Avalonia.Input.Cursor(Avalonia.Input.StandardCursorType.Hand),
            Child = Icon(path, size)
        };
        button.Tapped += (_, _) => click();
        return button;
    }

    static readonly ConditionalWeakTable<CoverImage, Bitmap> bitmaps = new();

    /// <summary>The cover as something Avalonia can draw; made once per picture.</summary>
    public static Bitmap? Bitmap(CoverImage? cover)
    {
        if (cover == null)
            return null;

        if (bitmaps.TryGetValue(cover, out var known))
            return known;

        try
        {
            var made = new Bitmap(new MemoryStream(cover.ToPng()));
            bitmaps.Add(cover, made);
            return made;
        }
        catch
        {
            return null;
        }
    }

    /// <summary>A square cover with rounded corners, or a music note where there is none.</summary>
    public static Border Art(CoverImage? cover, double size, double radius)
    {
        var bitmap = Bitmap(cover);

        Control child = bitmap != null
            ? new Image { Source = bitmap, Stretch = Stretch.UniformToFill }
            : new TextBlock
            {
                Text = "♪",
                FontSize = size * 0.45,
                Foreground = Dim,
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center
            };

        return new Border
        {
            Width = size,
            Height = size,
            CornerRadius = new CornerRadius(radius),
            ClipToBounds = true,
            Background = Faint,
            Child = child
        };
    }

    public static Color Mix(Islet.Color c, double amount) =>
        Color.FromArgb(255, (byte)(c.R * amount), (byte)(c.G * amount), (byte)(c.B * amount));
}
