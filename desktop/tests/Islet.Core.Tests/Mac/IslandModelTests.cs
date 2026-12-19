using System.Runtime.CompilerServices;
using Islet.Mac;

namespace Islet.Tests;

/// <summary>Keeps the model's files in a folder of their own, whatever else runs first.</summary>
static class TestData2
{
    [ModuleInitializer]
    public static void UseOwnFolder() =>
        Environment.SetEnvironmentVariable("ISLET_DATA", Path.Combine(Path.GetTempPath(), "islet-model-tests-" + Environment.ProcessId));
}

public class IslandSizeTests
{
    [Theory]
    [InlineData(MusicLook.Pill, 230, 32)]
    [InlineData(MusicLook.Disc, 34, 34)]
    [InlineData(MusicLook.Small, 170, 28)]
    [InlineData(MusicLook.Tiny, 96, 24)]
    [InlineData(MusicLook.Line, 190, 6)]
    public void Each_music_look_has_its_own_size_without_a_notch(MusicLook look, double width, double height) =>
        Assert.Equal((width, height), IslandModel.CompactSize(CompactKind.Music, look, IdleMode.Hide, 0));

    [Theory]
    [InlineData(MusicLook.Pill, 340)]
    [InlineData(MusicLook.Small, 300)]
    [InlineData(MusicLook.Tiny, 264)]
    // There is no room for a disc or a line behind the notch, so they are the pill
    [InlineData(MusicLook.Disc, 340)]
    [InlineData(MusicLook.Line, 340)]
    public void A_notch_is_stepped_around(MusicLook look, double width) =>
        Assert.Equal(width, IslandModel.CompactSize(CompactKind.Music, look, IdleMode.Hide, 200).Width);

    [Fact]
    public void Messages_and_timers_are_wider_than_the_notch()
    {
        Assert.Equal(420, IslandModel.CompactSize(CompactKind.Message, MusicLook.Pill, IdleMode.Hide, 200).Width);
        Assert.Equal(340, IslandModel.CompactSize(CompactKind.Timer, MusicLook.Pill, IdleMode.Hide, 200).Width);
    }

    [Fact]
    public void The_idle_clock_with_weather_is_wider_than_the_clock_alone() =>
        Assert.True(IslandModel.CompactSize(CompactKind.Idle, MusicLook.Pill, IdleMode.ClockWeather, 0).Width >
                    IslandModel.CompactSize(CompactKind.Idle, MusicLook.Pill, IdleMode.Clock, 0).Width);
}

public class IslandModelTests
{
    static IslandModel New()
    {
        AppSettings.Current.IdleMode = IdleMode.Hide;
        return new IslandModel();
    }

    [Fact]
    public void Starts_hidden_when_nothing_plays_and_idle_is_set_to_hide()
    {
        using var model = New();

        Assert.False(model.Visible);
        Assert.Equal(CompactKind.Idle, model.Compact);
        Assert.False(model.Expanded);
    }

    [Fact]
    public void The_idle_clock_shows_when_chosen()
    {
        AppSettings.Current.IdleMode = IdleMode.Clock;

        try
        {
            using var model = new IslandModel();
            Assert.True(model.Visible);
        }
        finally
        {
            AppSettings.Current.IdleMode = IdleMode.Hide;
        }
    }

    [Fact]
    public void Hovering_opens_it_and_leaving_closes_it_after_a_moment()
    {
        using var model = New();
        model.SetPage(IslandPage.Timer);

        model.Hover(true);
        Assert.True(model.Expanded);
        Assert.True(model.Visible);

        model.Hover(false);
        model.Tick();
        Assert.True(model.Expanded);   // not yet

        Thread.Sleep(450);
        model.Tick();
        Assert.False(model.Expanded);
        Assert.Equal(IslandPage.Now, model.Page);
        Assert.False(model.Visible);
    }

    [Fact]
    public void Staying_over_it_keeps_it_open()
    {
        using var model = New();
        model.Hover(true);

        Thread.Sleep(450);
        model.Tick();

        Assert.True(model.Expanded);
    }

    [Fact]
    public void Reveal_opens_a_page_even_when_hidden_and_closes_it_again()
    {
        using var model = New();

        model.Reveal(IslandPage.Shelf, seconds: 0.05);
        Assert.True(model.Expanded);
        Assert.True(model.Visible);
        Assert.Equal(IslandPage.Shelf, model.Page);

        Thread.Sleep(120);
        model.Tick();
        Assert.False(model.Expanded);
        Assert.False(model.Visible);
    }

    [Fact]
    public void Starting_a_timer_opens_its_page_and_the_closed_island_shows_it()
    {
        using var model = New();
        model.StartTimer(25, focus: true);

        Assert.Equal(IslandPage.Timer, model.Page);
        Assert.True(model.Expanded);
        Assert.True(model.Timer.Focus);
        Assert.Equal(CountdownState.Running, model.Timer.State);
        Assert.Equal(CompactKind.Timer, model.Compact);

        model.Timer.Stop();
    }

    [Fact]
    public void A_message_takes_over_for_a_moment_then_goes()
    {
        using var model = New();

        model.ShowHud("Copied", "doc.on.doc", seconds: 0.05);
        Assert.Equal(CompactKind.Message, model.Compact);
        Assert.True(model.Visible);

        Thread.Sleep(120);
        model.Tick();
        Assert.Null(model.Hud);
        Assert.Equal(CompactKind.Idle, model.Compact);
    }

    [Fact]
    public void Dropped_files_land_on_the_shelf_and_show_it()
    {
        using var model = New();
        string file = Path.Combine(Path.GetTempPath(), $"islet-drop-{Guid.NewGuid():N}.txt");
        File.WriteAllText(file, "hi");

        try
        {
            AppSettings.Current.ShelfEnabled = true;
            model.Drop(new[] { file });

            Assert.Contains(file, model.Shelf.Items.ToList());
            Assert.Equal(IslandPage.Shelf, model.Page);
            Assert.True(model.Expanded);
        }
        finally
        {
            model.Shelf.Clear();
            File.Delete(file);
        }
    }

    [Fact]
    public void Nothing_is_kept_when_the_shelf_is_off()
    {
        using var model = New();
        string file = Path.Combine(Path.GetTempPath(), $"islet-drop-{Guid.NewGuid():N}.txt");
        File.WriteAllText(file, "hi");

        try
        {
            AppSettings.Current.ShelfEnabled = false;
            model.Drop(new[] { file });

            Assert.Empty(model.Shelf.Items);
            Assert.False(model.Expanded);
        }
        finally
        {
            AppSettings.Current.ShelfEnabled = true;
            File.Delete(file);
        }
    }

    [Fact]
    public void Only_screenshots_are_taken_from_the_desktop()
    {
        Assert.True(ScreenshotFolderWatcher.LooksLikeScreenshot("/Users/a/Desktop/Screenshot 2026-12-19 at 10.15.30.png"));
        Assert.True(ScreenshotFolderWatcher.LooksLikeScreenshot("/Users/a/Desktop/Screen Shot 2020-01-01 at 1.00.00 PM.png"));
        Assert.False(ScreenshotFolderWatcher.LooksLikeScreenshot("/Users/a/Desktop/.Screenshot temp.png"));
        Assert.False(ScreenshotFolderWatcher.LooksLikeScreenshot("/Users/a/Desktop/notes.png"));
        Assert.False(ScreenshotFolderWatcher.LooksLikeScreenshot("/Users/a/Desktop/Screenshot notes.txt"));
    }
}

public class LaunchAtLoginTests
{
    [Fact]
    public void Turning_it_on_writes_the_agent_and_off_removes_it()
    {
        string home = Path.Combine(Path.GetTempPath(), "islet-home-" + Guid.NewGuid().ToString("N"));

        try
        {
            Assert.False(LaunchAtLogin.IsEnabled(home));

            LaunchAtLogin.Set(true, "/Applications/Islet.app/Contents/MacOS/Islet", home);
            Assert.True(LaunchAtLogin.IsEnabled(home));

            string text = File.ReadAllText(LaunchAtLogin.AgentPath(home));
            Assert.Contains("<string>com.islet.desktop</string>", text);
            Assert.Contains("<string>/Applications/Islet.app/Contents/MacOS/Islet</string>", text);
            Assert.Contains("<key>RunAtLoad</key>", text);

            LaunchAtLogin.Set(false, "", home);
            Assert.False(LaunchAtLogin.IsEnabled(home));
        }
        finally
        {
            if (Directory.Exists(home)) Directory.Delete(home, true);
        }
    }

    [Fact]
    public void A_path_with_special_characters_is_escaped() =>
        Assert.Contains("A &amp; B", LaunchAtLogin.Plist("/Apps/A & B/Islet"));
}
