using System.Runtime.InteropServices;

namespace Islet.Mac
{
    /// <summary>The Objective-C runtime, just enough to send a message to an object.</summary>
    internal static class Objc
    {
        const string Lib = "/usr/lib/libobjc.dylib";

        [DllImport(Lib, EntryPoint = "objc_getClass")] static extern IntPtr GetClass(string name);
        [DllImport(Lib, EntryPoint = "sel_registerName")] static extern IntPtr RegisterName(string name);
        [DllImport(Lib, EntryPoint = "objc_msgSend")] public static extern IntPtr Send(IntPtr receiver, IntPtr selector);
        [DllImport(Lib, EntryPoint = "objc_msgSend")] public static extern IntPtr SendPtr(IntPtr receiver, IntPtr selector, IntPtr argument);
        [DllImport(Lib, EntryPoint = "objc_msgSend")] public static extern IntPtr SendPtrPtr(IntPtr receiver, IntPtr selector, IntPtr first, IntPtr second);
        [DllImport(Lib, EntryPoint = "objc_msgSend")] public static extern byte SendLongReturnsBool(IntPtr receiver, IntPtr selector, long value);
        [DllImport(Lib, EntryPoint = "objc_msgSend")] public static extern void SendLong(IntPtr receiver, IntPtr selector, long value);
        [DllImport(Lib, EntryPoint = "objc_msgSend")] public static extern void SendBool(IntPtr receiver, IntPtr selector, byte value);
        [DllImport(Lib, EntryPoint = "objc_msgSend")] public static extern double SendReturnsDouble(IntPtr receiver, IntPtr selector);

        public static IntPtr Class(string name) => GetClass(name);

        public static IntPtr Sel(string name) => RegisterName(name);

        /// <summary>An NSString with this text (autoreleased: the run loop's pool frees it).</summary>
        public static IntPtr String(string text)
        {
            IntPtr utf8 = Marshal.StringToCoTaskMemUTF8(text);

            try
            {
                return SendPtr(Class("NSString"), Sel("stringWithUTF8String:"), utf8);
            }
            finally
            {
                Marshal.FreeCoTaskMem(utf8);
            }
        }

        public static string? ToManaged(IntPtr nsString)
        {
            if (nsString == IntPtr.Zero)
                return null;

            return Marshal.PtrToStringUTF8(Send(nsString, Sel("UTF8String")));
        }
    }
}
