/*
 * WAVEX SDK, C API (wavex.dll). Connect a device to a WAVEX gateway from any language that can call C.
 * https://github.com/wavexVPN/wavex-sdk
 *
 * Rules
 *   - Every function may be called from any thread.
 *   - Strings the library returns belong to you: free them with wavex_free().
 *   - On failure a function returns 0 or NULL; wavex_last_error() says why.
 *   - wavex.dll needs wintun.dll (https://www.wintun.net) next to it, and administrator rights. The kill switch also
 *     needs the program to run as a Windows service with its own service SID (SERVICE_SID_TYPE_UNRESTRICTED).
 */
#ifndef WAVEX_H
#define WAVEX_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/* Called on a library thread for every state change, with {"state": "...", "message": "..."}.
 * state is one of: disconnected, connecting, connected, reconnecting. The string is only valid during the call. */
typedef void (*wavex_event_cb)(const char *event_json, void *user);

/* The library's version, e.g. "0.1.0". Free with wavex_free. */
char *wavex_version(void);

/* Why the last call failed. Free with wavex_free. */
char *wavex_last_error(void);

/* Free a string the library returned. */
void wavex_free(char *s);

/* Prepare a connection.
 *   device_file   the contents of a NAME.wavex file (from `wavex-gateway add NAME`)
 *   options_json  NULL, or {"route_all": true, "kill_switch": false, "adapter_name": "WAVEX", "device_info": "MyApp 1.0"}
 *   cb, user      NULL, or a function to hear state changes; user is handed back as is
 * Returns a handle (> 0), or 0 on error. */
int64_t wavex_create(const char *device_file, const char *options_json, wavex_event_cb cb, void *user);

/* Handshake and bring the tunnel up. Blocks until connected (returns 1) or failed / timed out (returns 0).
 * timeout_ms 0 means 30 seconds. Call it from a background thread. The connection then keeps itself up
 * (it reconnects after network changes) until wavex_disconnect. */
int wavex_connect(int64_t handle, int timeout_ms);

/* Close the tunnel and undo the network settings. Returns 1, or 0 on error. */
int wavex_disconnect(int64_t handle);

/* The connection as JSON (free with wavex_free), or NULL for an unknown handle:
 * {"state", "server", "tunnel_ipv4", "tunnel_ipv6", "dns": [], "connected_at", "last_handshake", "rx_bytes", "tx_bytes"} */
char *wavex_status(int64_t handle);

/* Disconnect if needed and free the handle. */
void wavex_destroy(int64_t handle);

#ifdef __cplusplus
}
#endif

#endif /* WAVEX_H */
