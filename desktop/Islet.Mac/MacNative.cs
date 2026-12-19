using System.Runtime.InteropServices;

namespace Islet.Mac
{
    /// <summary>
    /// The few things Avalonia can't do for a window that floats over the menu bar like the island:
    /// run without a Dock icon, sit above everything, and follow you across Spaces.
    /// They call the Objective-C runtime directly, so nothing needs installing.
    /// </summary>
    public static class MacNative
    {
        // NSApplicationActivationPolicyAccessory: no Dock icon, no menu bar of its own
        const long AccessoryPolicy = 1;

        // NSStatusWindowLevel: above the menu bar's items
        public const long StatusWindowLevel = 25;

        // canJoinAllSpaces | stationary | ignoresCycle; leaving out fullScreenAuxiliary keeps it out of full-screen apps
        const long IslandBehaviour = 1 | 16 | 64;

        /// <summary>Hides the Dock icon. Call before the first window shows.</summary>
        public static void HideFromDock()
        {
            if (!OperatingSystem.IsMacOS())
                return;

            IntPtr app = Objc.Send(Objc.Class("NSApplication"), Objc.Sel("sharedApplication"));
            Objc.SendLongReturnsBool(app, Objc.Sel("setActivationPolicy:"), AccessoryPolicy);
        }

        /// <summary>Makes a window (the pointer Avalonia gives for it) float above the menu bar, on every Space.</summary>
        public static void FloatAboveMenuBar(IntPtr nsWindow)
        {
            if (!OperatingSystem.IsMacOS() || nsWindow == IntPtr.Zero)
                return;

            Objc.SendLong(nsWindow, Objc.Sel("setLevel:"), StatusWindowLevel);
            Objc.SendLong(nsWindow, Objc.Sel("setCollectionBehavior:"), IslandBehaviour);
            Objc.SendBool(nsWindow, Objc.Sel("setHidesOnDeactivate:"), 0);
            Objc.SendBool(nsWindow, Objc.Sel("setHasShadow:"), 0);
        }

        /// <summary>How tall the menu bar is. Macs with a notch have a taller one (about 37 points; others 24).</summary>
        public static double MenuBarThickness()
        {
            if (!OperatingSystem.IsMacOS())
                return 24;

            try
            {
                IntPtr bar = Objc.Send(Objc.Class("NSStatusBar"), Objc.Sel("systemStatusBar"));
                double thickness = Objc.SendReturnsDouble(bar, Objc.Sel("thickness"));
                return thickness > 0 ? thickness : 24;
            }
            catch
            {
                return 24;
            }
        }

        /// <summary>The camera housing's width in points, or 0 on a Mac without a notch. Estimated from the menu bar's height.</summary>
        public static double NotchWidth() => MenuBarThickness() > 30 ? 200 : 0;
    }
}
