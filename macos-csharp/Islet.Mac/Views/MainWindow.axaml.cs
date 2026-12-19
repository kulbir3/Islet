using Avalonia.Controls;
using Avalonia.Interactivity;
using Islet.Mac.Services;

namespace Islet.Mac.Views;

public partial class MainWindow : Window
{
    private readonly MacMediaController _media = new();

    public MainWindow() => InitializeComponent();

    private async void PlayPause_Click(object? sender, RoutedEventArgs e) =>
        await RunMediaAction(() => _media.PlayPauseAsync());

    private async void Next_Click(object? sender, RoutedEventArgs e) =>
        await RunMediaAction(() => _media.NextAsync());

    private async Task RunMediaAction(Func<Task> action)
    {
        try
        {
            await action();
            StatusText.Text = "Command sent to Apple Music.";
        }
        catch (Exception ex)
        {
            StatusText.Text = $"Could not control Music: {ex.Message}";
        }
    }

    private void Overview_Click(object? sender, RoutedEventArgs e) => SetStatus("Overview");
    private void NowPlaying_Click(object? sender, RoutedEventArgs e) => SetStatus("Now Playing");
    private void Stats_Click(object? sender, RoutedEventArgs e) => SetStatus("Listening Stats — port in progress");
    private void Timer_Click(object? sender, RoutedEventArgs e) => SetStatus("Timer & Focus — port in progress");
    private void Clipboard_Click(object? sender, RoutedEventArgs e) => SetStatus("Clipboard — macOS permissions integration in progress");
    private void Settings_Click(object? sender, RoutedEventArgs e) => SetStatus("Settings — port in progress");

    private void SetStatus(string section) => StatusText.Text = section;
}
