namespace Islet
{
    public enum MediaSource
    {
        Spotify,
        AppleMusic,
        Browser,
        Other
    }

    public enum PlaybackRepeat
    {
        None,
        Track,
        List
    }

    /// <summary>Things the song-reading code needs to agree on, whichever platform it reads from.</summary>
    public static class MediaDefaults
    {
        // Shown until a player reports a title; browsers do that for a moment while a page loads
        public const string UnknownTitle = "Unknown track";
    }

    public static class MediaRules
    {
        /// <summary>The button cycles off, repeat all, repeat one, like most players.</summary>
        public static PlaybackRepeat RepeatAfter(PlaybackRepeat? mode) => mode switch
        {
            PlaybackRepeat.List => PlaybackRepeat.Track,
            PlaybackRepeat.Track => PlaybackRepeat.None,
            _ => PlaybackRepeat.List
        };
    }

    /// <summary>What is playing, as the island needs it.</summary>
    public sealed record TrackInfo(
        string Title,
        string Artist,
        string Album,
        bool Playing,
        CoverImage? Artwork,
        TimeSpan Position,
        TimeSpan Duration,
        DateTimeOffset PositionUpdated,
        MediaSource Source,
        string SourceName,
        string ProcessName,
        double Rate = 1,
        bool? Shuffle = null,
        PlaybackRepeat? Repeat = null,
        bool CanShuffle = false,
        bool CanRepeat = false,
        string? Site = null,
        bool VideoClip = false,
        bool Mix = false,
        bool Edited = false)
    {
        /// <summary>Where playback is now; players only report it now and then.</summary>
        public TimeSpan PositionAt(DateTimeOffset now) =>
            Playing && PositionUpdated > DateTimeOffset.MinValue
                ? Position + (now - PositionUpdated) * Rate
                : Position;
    }
}
