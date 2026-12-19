using System.Text.Json;
using Islet;

namespace Islet.Tests;

public class UpdateServiceTests
{
    static JsonElement Release(string tag, bool withZip = true, bool signed = true) => JsonDocument.Parse($$"""
    {
      "tag_name": "{{tag}}",
      "html_url": "https://github.com/Prathambist/Islet/releases/tag/{{tag}}",
      "assets": [
        { "name": "notes.txt", "browser_download_url": "https://x/notes.txt" }
        {{(withZip ? """, { "name": "Islet-win-x64.zip", "browser_download_url": "https://x/app.zip" }""" : "")}}
        {{(signed ? """, { "name": "Islet-win-x64.zip.sig", "browser_download_url": "https://x/app.zip.sig" }""" : "")}}
      ]
    }
    """).RootElement.Clone();

    [Fact]
    public void Offers_only_signed_releases()
    {
        Assert.Equal("https://x/app.zip.sig", UpdateService.ParseRelease(Release("v1.2.0"), Installed)!.SignatureUrl);
        Assert.Null(UpdateService.ParseRelease(Release("v1.2.0", signed: false), Installed));
    }

    static readonly Version Installed = new(1, 1, 0);

    [Fact]
    public void Offers_a_newer_release()
    {
        var release = UpdateService.ParseRelease(Release("v1.2.0"), Installed);

        Assert.NotNull(release);
        Assert.Equal(new Version(1, 2, 0), release!.Version);
        Assert.Equal("https://x/app.zip", release.ZipUrl);
    }

    [Theory]
    [InlineData("v1.1.0")]
    [InlineData("v1.0.9")]
    [InlineData("1.1")]
    public void Ignores_same_or_older_releases(string tag)
    {
        Assert.Null(UpdateService.ParseRelease(Release(tag), Installed));
    }

    [Fact]
    public void Two_part_tags_are_compared_correctly()
    {
        Assert.NotNull(UpdateService.ParseRelease(Release("v1.2"), Installed));
    }

    [Fact]
    public void Release_notes_come_out_as_plain_lines()
    {
        var notes = UpdateService.NotesFromMarkdown(string.Join("LF",
            "## What's Changed", "", "* **Listening** page with [charts](https://x)", "- Fix the screensaver by @someone in https://github.com/x/pull/3",
            "1. Faster startup", "", "**Full Changelog**: https://github.com/x/compare/v1...v2").Replace("LF", "\n"));

        Assert.Equal(new[] { "Listening page with charts", "Fix the screensaver", "Faster startup" }, notes);
        Assert.Empty(UpdateService.NotesFromMarkdown("**Full Changelog**: https://github.com/x/compare/v1...v2"));
        Assert.Empty(UpdateService.NotesFromMarkdown(null));
    }

    [Fact]
    public void Commit_titles_become_notes_newest_first()
    {
        var compare = JsonDocument.Parse("""
        { "commits": [
          { "commit": { "message": "Add Listening page" } },
          { "commit": { "message": "Merge branch 'main'" } },
          { "commit": { "message": "Steady screensaver layoutLFLFLonger explanation" } }
        ] }
        """.Replace("LF", "\\n")).RootElement;

        Assert.Equal(new[] { "Steady screensaver layout", "Add Listening page" }, UpdateService.NotesFromCommits(compare));
    }

    [Fact]
    public void Ignores_pre_release_style_tags_and_missing_zips()
    {
        Assert.Null(UpdateService.ParseRelease(Release("v1.2.0-beta"), Installed));
        Assert.Null(UpdateService.ParseRelease(Release("v9.0.0", withZip: false), Installed));
    }

    [Theory]
    [InlineData("https://github.com/Prathambist/Islet/releases/tag/v2.8.0", "v2.8.0")]
    [InlineData("https://github.com/Prathambist/Islet/releases/tag/v2.8.0/", "v2.8.0")]
    [InlineData("https://github.com/Prathambist/Islet/releases", null)]
    [InlineData("https://github.com/login?return_to=x", null)]
    public void The_latest_release_page_redirect_gives_the_tag(string location, string? tag)
    {
        Assert.Equal(tag, UpdateService.TagFromLatest(new Uri(location)));
        Assert.Null(UpdateService.TagFromLatest(null));
    }

    [Fact]
    public void A_newer_tag_alone_gives_the_release_files_beside_it()
    {
        var release = UpdateService.ReleaseFromTag("v1.2.0", Installed);

        Assert.NotNull(release);
        Assert.Equal(new Version(1, 2, 0), release!.Version);
        Assert.Equal("https://github.com/Prathambist/Islet/releases/download/v1.2.0/Islet-win-x64.zip", release.ZipUrl);
        Assert.Equal(release.ZipUrl + ".sig", release.SignatureUrl);
        Assert.Null(UpdateService.ReleaseFromTag("v1.1.0", Installed));
        Assert.Null(UpdateService.ReleaseFromTag("v1.2.0-beta", Installed));
    }

    [Fact]
    public void Notes_come_from_the_releases_feed_for_that_tag_only()
    {
        const string feed = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <link rel="alternate" type="text/html" href="https://github.com/Prathambist/Islet/releases/tag/v2.7.2"/>
                <content type="html">&lt;h2&gt;What&#39;s Changed&lt;/h2&gt;
            &lt;ul&gt;
            &lt;li&gt;Auto-install updates &amp;amp; a Glass theme by &lt;a href=&quot;https://github.com/x&quot;&gt;@x&lt;/a&gt; in &lt;a href=&quot;https://github.com/Prathambist/Islet/pull/3&quot;&gt;#3&lt;/a&gt;&lt;/li&gt;
            &lt;li&gt;Faster &lt;strong&gt;startup&lt;/strong&gt;&lt;/li&gt;
            &lt;/ul&gt;
            &lt;p&gt;&lt;strong&gt;Full Changelog&lt;/strong&gt;: &lt;a href=&quot;https://github.com/x/compare/v2.7.1...v2.7.2&quot;&gt;v2.7.1...v2.7.2&lt;/a&gt;&lt;/p&gt;</content>
              </entry>
              <entry>
                <link rel="alternate" type="text/html" href="https://github.com/Prathambist/Islet/releases/tag/v2.7.1"/>
                <content type="html">&lt;p&gt;&lt;strong&gt;Full Changelog&lt;/strong&gt;: v2.7.0...v2.7.1&lt;/p&gt;</content>
              </entry>
            </feed>
            """;

        Assert.Equal(new[] { "Auto-install updates & a Glass theme", "Faster startup" }, UpdateService.NotesFromFeed(feed, "v2.7.2"));
        Assert.Empty(UpdateService.NotesFromFeed(feed, "v2.7.1"));
        Assert.Empty(UpdateService.NotesFromFeed(feed, "v9.9.9"));
    }
}

public class FullscreenRuleTests
{
    static AppSettings With(bool hideByDefault, params (string Process, FullscreenRule Rule)[] apps) => new()
    {
        HideInFullscreen = hideByDefault,
        FullscreenApps = apps.Select(a => new FullscreenApp { ProcessName = a.Process, DisplayName = a.Process, Rule = a.Rule }).ToList()
    };

    [Fact]
    public void Default_rule_follows_the_main_switch()
    {
        Assert.True(With(true).ShouldHideFor("game"));
        Assert.False(With(false).ShouldHideFor("game"));
        Assert.True(With(true, ("game", FullscreenRule.Default)).ShouldHideFor("game"));
    }

    [Fact]
    public void Per_app_rules_override_the_main_switch()
    {
        var settings = With(true, ("vlc", FullscreenRule.Show));
        Assert.False(settings.ShouldHideFor("vlc"));
        Assert.True(settings.ShouldHideFor("game"));

        settings = With(false, ("POWERPNT", FullscreenRule.Hide));
        Assert.True(settings.ShouldHideFor("powerpnt"));
        Assert.False(settings.ShouldHideFor("chrome"));
    }
}

public class SpringTests
{
    static void Run(Spring spring, double seconds)
    {
        for (double t = 0; t < seconds; t += 1.0 / 60)
            spring.Step(1.0 / 60);
    }

    [Fact]
    public void Settles_on_the_target()
    {
        var spring = new Spring(38, 0.5, 0.8) { Target = 172 };
        Run(spring, 3);

        Assert.True(spring.IsSettled);
        Assert.Equal(172, spring.Value, 2);
    }

    [Fact]
    public void Bouncy_spring_overshoots_and_critical_does_not()
    {
        var bouncy = new Spring(0, 0.5, 0.5) { Target = 100 };
        var critical = new Spring(0, 0.5, 1) { Target = 100 };
        double bouncyMax = 0, criticalMax = 0;

        for (int i = 0; i < 180; i++)
        {
            bouncy.Step(1.0 / 60);
            critical.Step(1.0 / 60);
            bouncyMax = Math.Max(bouncyMax, bouncy.Value);
            criticalMax = Math.Max(criticalMax, critical.Value);
        }

        Assert.True(bouncyMax > 105);
        Assert.True(criticalMax <= 100.5);
    }

    [Fact]
    public void Retargeting_keeps_momentum()
    {
        var spring = new Spring(0, 0.5, 0.8) { Target = 100 };
        Run(spring, 0.1);
        double velocity = spring.Velocity;

        spring.Target = 0;

        Assert.Equal(velocity, spring.Velocity);
        Assert.True(velocity > 0);
    }

    [Fact]
    public void Large_frame_gaps_stay_stable()
    {
        var spring = new Spring(0, 0.3, 0.7) { Target = 400 };

        for (int i = 0; i < 20; i++)
            spring.Step(0.25);

        Assert.InRange(spring.Value, 399, 401);
    }
}



public class LyricOffsetsTests
{
    [Fact]
    public void A_songs_lyric_timing_is_remembered_by_artist_and_title()
    {
        LyricOffsets.Set("Daft Punk", "Instant Crush", 1.5);

        // The same song from another player, written a little differently, finds the same timing
        Assert.Equal(1.5, LyricOffsets.For("DAFT PUNK", "Instant Crush"));
        Assert.Equal(0, LyricOffsets.For("Daft Punk", "Get Lucky"));

        LyricOffsets.Set("Daft Punk", "Instant Crush", 0);
        Assert.Equal(0, LyricOffsets.For("Daft Punk", "Instant Crush"));
    }
}

public class IslandEdgeTests
{




    // A Windows 11 taskbar on a 1920 wide screen: widgets on the left, Start and the apps in the
    // middle, the tray and clock on the right
    static readonly (double Left, double Right)[] Buttons =
    {
        (0, 160),
        (720, 760), (760, 800), (800, 1200),
        (1600, 1700), (1700, 1920)
    };












}

public class NepaliDateTests
{
    [Theory]
    [InlineData(2024, 4, 13, 2081, 1, 1)]   // New Year 2081
    [InlineData(2025, 4, 14, 2082, 1, 1)]   // New Year 2082
    [InlineData(2026, 4, 14, 2083, 1, 1)]   // New Year 2083
    [InlineData(2026, 4, 13, 2082, 12, 30)] // the day before: the last of Chaitra
    [InlineData(2026, 11, 15, 2083, 7, 29)] // Kartik 29
    public void Converts_to_Bikram_Sambat(int y, int m, int d, int bsYear, int bsMonth, int bsDay) =>
        Assert.Equal((bsYear, bsMonth, bsDay), NepaliDate.From(new DateTime(y, m, d)));

    [Fact]
    public void Writes_it_in_English_letters_or_Nepali()
    {
        var day = new DateTime(2026, 11, 15);

        Assert.Equal("Kartik 29", NepaliDate.MonthDay(day, inNepali: false));
        Assert.Equal("कात्तिक २९", NepaliDate.MonthDay(day, inNepali: true));
        Assert.Equal("आइतबार, कात्तिक २९", NepaliDate.Long(day, inNepali: true));
        Assert.Equal("२०८३", NepaliDate.Digits(2083));
    }

    [Fact]
    public void Says_nothing_outside_its_table() =>
        Assert.Null(NepaliDate.From(new DateTime(2000, 1, 1)));
}

public class DateTextTests
{
    [Fact]
    public void Dates_follow_the_languages_own_order()
    {
        var before = System.Globalization.CultureInfo.CurrentCulture;

        try
        {
            var day = new DateTime(2026, 11, 15);

            System.Globalization.CultureInfo.CurrentCulture = new System.Globalization.CultureInfo("en-US");
            Assert.Equal("Sunday, November 15", DateText.Long(day));
            Assert.Equal("Sun, Nov 15", DateText.Short(day));

            System.Globalization.CultureInfo.CurrentCulture = new System.Globalization.CultureInfo("en-GB");
            Assert.Equal("Sunday, 15 November", DateText.Long(day));
        }
        finally
        {
            System.Globalization.CultureInfo.CurrentCulture = before;
        }
    }
}

public class TaskbarButtonsTests
{



}

public class TaskbarRoomTests
{
    static readonly double[] Widths = { 248, 140, 40 };

    // Start and the apps from 400 to 1200, the tray from 1500 to the edge
    static readonly List<(double Left, double Right)> Buttons = new() { (400, 1200), (1500, 1920) };








}
