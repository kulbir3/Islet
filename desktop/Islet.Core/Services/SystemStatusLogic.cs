namespace Islet
{
    public enum StatusLayout
    {
        Pill,
        Small,
        Ring
    }

    public enum DeviceChange
    {
        Connected,
        Disconnected,
        AudioOutput
    }

    public static class SystemStatus
    {
        /// <summary>Volume and brightness take the shape of whatever the island currently is.</summary>
        public static StatusLayout LayoutFor(bool idle, IdleMode idleMode, MusicLook musicLook)
        {
            if (idle)
            {
                return idleMode switch
                {
                    IdleMode.Circle => StatusLayout.Ring,
                    IdleMode.Notch => StatusLayout.Small,
                    _ => StatusLayout.Pill
                };
            }

            return musicLook switch
            {
                MusicLook.Disc => StatusLayout.Ring,
                MusicLook.Small or MusicLook.Tiny or MusicLook.Line => StatusLayout.Small,
                _ => StatusLayout.Pill
            };
        }

        public static string VolumeGlyph(float level, bool muted) =>
            muted || level <= 0.001f ? ""
            : level < 0.34f ? ""
            : level < 0.67f ? ""
            : "";

        public static string DeviceText(DeviceChange change) => change switch
        {
            DeviceChange.Connected => "Connected",
            DeviceChange.Disconnected => "Disconnected",
            _ => "Now playing"
        };
    }

    /// <summary>
    /// One device can report several times at once (Bluetooth classic, Bluetooth LE and
    /// the audio output switching to it), which should only show up once.
    /// </summary>
    public sealed class DeviceNoticeFilter
    {
        static readonly TimeSpan Window = TimeSpan.FromSeconds(3);

        DateTime lastTime = DateTime.MinValue;
        string lastName = "";
        DeviceChange lastChange;

        public bool ShouldShow(string name, DeviceChange change, DateTime now)
        {
            if (string.IsNullOrWhiteSpace(name))
                return false;

            if (now - lastTime < Window && (change == DeviceChange.AudioOutput || (name == lastName && change == lastChange)))
                return false;

            lastTime = now;
            lastName = name;
            lastChange = change;
            return true;
        }
    }
}
