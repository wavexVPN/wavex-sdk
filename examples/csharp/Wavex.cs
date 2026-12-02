// WAVEX SDK from C# (.NET 6+, Windows x64). Put wavex.dll and wintun.dll next to your .exe; run as administrator.
//
//   using var vpn = new Wavex(File.ReadAllText("phone.wavex"), routeAll: true);
//   vpn.StateChanged += (state, message) => Console.WriteLine($"{state}: {message}");
//   await Task.Run(() => vpn.Connect());            // blocks until connected: keep it off the UI thread
//   Console.WriteLine(vpn.StatusJson());
//   vpn.Disconnect();

using System;
using System.Runtime.InteropServices;
using System.Text.Json;

public sealed class Wavex : IDisposable
{
    [UnmanagedFunctionPointer(CallingConvention.Cdecl)]
    private delegate void EventCallback(IntPtr eventJson, IntPtr user);

    [DllImport("wavex.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern long wavex_create([MarshalAs(UnmanagedType.LPUTF8Str)] string deviceFile,
        [MarshalAs(UnmanagedType.LPUTF8Str)] string? optionsJson, EventCallback? cb, IntPtr user);
    [DllImport("wavex.dll", CallingConvention = CallingConvention.Cdecl)] private static extern int wavex_connect(long h, int timeoutMs);
    [DllImport("wavex.dll", CallingConvention = CallingConvention.Cdecl)] private static extern int wavex_disconnect(long h);
    [DllImport("wavex.dll", CallingConvention = CallingConvention.Cdecl)] private static extern IntPtr wavex_status(long h);
    [DllImport("wavex.dll", CallingConvention = CallingConvention.Cdecl)] private static extern void wavex_destroy(long h);
    [DllImport("wavex.dll", CallingConvention = CallingConvention.Cdecl)] private static extern IntPtr wavex_last_error();
    [DllImport("wavex.dll", CallingConvention = CallingConvention.Cdecl)] private static extern IntPtr wavex_version();
    [DllImport("wavex.dll", CallingConvention = CallingConvention.Cdecl)] private static extern void wavex_free(IntPtr s);

    private readonly long _handle;
    private readonly EventCallback _callback; // kept alive as long as the connection: the library calls it

    /// <summary>state (disconnected, connecting, connected, reconnecting) and a sentence to show.</summary>
    public event Action<string, string>? StateChanged;

    public static string Version => Take(wavex_version());

    public Wavex(string deviceFile, bool routeAll = true, bool killSwitch = false, string deviceInfo = "")
    {
        _callback = (json, _) =>
        {
            using var doc = JsonDocument.Parse(Marshal.PtrToStringUTF8(json) ?? "{}");
            StateChanged?.Invoke(doc.RootElement.GetProperty("state").GetString() ?? "", doc.RootElement.GetProperty("message").GetString() ?? "");
        };
        var options = JsonSerializer.Serialize(new { route_all = routeAll, kill_switch = killSwitch, device_info = deviceInfo });
        _handle = wavex_create(deviceFile, options, _callback, IntPtr.Zero);
        if (_handle == 0) throw new InvalidOperationException(Take(wavex_last_error()));
    }

    /// <summary>Blocks until connected; throws with the reason if it can't.</summary>
    public void Connect(int timeoutMs = 30000)
    {
        if (wavex_connect(_handle, timeoutMs) == 0) throw new InvalidOperationException(Take(wavex_last_error()));
    }

    public void Disconnect() => wavex_disconnect(_handle);

    /// <summary>{"state", "server", "tunnel_ipv4", "tunnel_ipv6", "dns", "connected_at", "last_handshake", "rx_bytes", "tx_bytes"}</summary>
    public string StatusJson() => Take(wavex_status(_handle));

    public void Dispose() => wavex_destroy(_handle);

    private static string Take(IntPtr p)
    {
        if (p == IntPtr.Zero) return "";
        try { return Marshal.PtrToStringUTF8(p) ?? ""; } finally { wavex_free(p); }
    }
}
