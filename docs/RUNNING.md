# Running MRBEAN

Windows, PowerShell, from the repository root. Phones need USB debugging switched on.

## Everyday start

Start the server:

```powershell
.\scripts\start.ps1 -Usb
```

Install the app on every plugged-in phone:

```powershell
.\scripts\install.ps1
```

Then on each phone:

1. Open **MRBEAN**. On the login screen tap **Server** and enter the address `start.ps1` printed.
2. Create an account (or log in).
3. Allow the permissions. Turn on Bluetooth, Wi-Fi and location.

When finished:

```powershell
.\scripts\stop.ps1
```

If PowerShell refuses to run scripts, allow them for the current window:

```powershell
Set-ExecutionPolicy -Scope Process Bypass
```

## USB or Wi-Fi

| | `start.ps1 -Usb` | `start.ps1` |
|---|---|---|
| Address in the app | `http://127.0.0.1:8080` | `http://<laptop IP>:8080` (printed) |
| Phone must be | plugged in to upload and log in | on the same network |
| Firewall | nothing to do | inbound TCP 8080 must be allowed |

The mesh between phones uses Bluetooth and Wi-Fi Direct and needs neither. To show offline behaviour, unplug the
phones (USB) or turn the server off.

For Wi-Fi, open the port once, in a PowerShell window run as administrator:

```powershell
New-NetFirewallRule -DisplayName "MRBEAN server" -Direction Inbound -Protocol TCP -LocalPort 8080 -Action Allow -Profile Private
```

Campus and guest networks often block devices from reaching each other, and a VPN such as Cloudflare WARP can too.
Use USB or a phone hotspot then.

The phone remembers the upload address it received at login. If the address changes (new network, or switching
between USB and Wi-Fi), set the new one in the app and log in again.

## Rescuer account

Every new account is a survivor. Register it on the phone, then promote it:

```powershell
.\online-backend\scripts\set-role.ps1 -Email rescuer@example.com
```

On that phone open **Profile → Check my role**. The app switches to the rescuer view and downloads offline access.
`set-role.ps1` signs in with the administrator from `online-backend\.env`.

## Two-phone demo

1. Server started, app installed, one survivor phone and one rescuer phone logged in.
2. Cut the server (`.\scripts\stop.ps1`) to show offline working.
3. Survivor: **SEND SOS**, slide.
4. Rescuer: wait about a minute nearby, then **MESH SCAN**; open **SOS** and **Map**.
5. Start the server again. The records upload by themselves; "Waiting to upload" falls to 0.

Two phones that both run this app have not yet been tested together. Try this before relying on it.

## Rebuilding

| Changed | Command |
|---|---|
| Flutter or Android code | `.\scripts\install.ps1 -Build` |
| Mesh engine (`mesh_engine\`) | `.\scripts\install.ps1 -Engine` |
| Server code | `.\scripts\stop.ps1`, then `.\scripts\start.ps1 -Rebuild` |

After an engine change the server's copy of the engine core also needs
`online-backend\scripts\update-engine-core.ps1`. The committed copy is currently older than the engine source.

A build rewrites a few generated files under `Frontend\linux`, `macos`, `windows` and `analysis_options.yaml`.
They do not need committing.

## First-time setup on a new machine

| Needed | Used here | Override |
|---|---|---|
| Flutter | `F:\programs\flutter` | `install.ps1 -Flutter` |
| Android SDK and JDK 17 | `F:\projects\capstone\mrbean\mesh_engine\.tooling` (set with `flutter config`) | `install.ps1 -EngineTooling`, or set `JAVA_HOME` |
| MongoDB 7 | `F:\programs\mongodb` | `start.ps1 -Mongod`, `-MongoData` |
| `adb` | on `PATH` | |
| Server keys | `.tooling\lab-authority` | `MRBEAN_KEY_DIR` in `.env` |

Copy `online-backend\.env.example` to `online-backend\.env` and fill it in (see
[operations](../online-backend/docs/operations.md)). `MRBEAN_PUBLIC_URL` is ignored by `start.ps1`, which works out
the address itself. The server keys must match the public keys built into the app, otherwise login fails with
"different keys". Never commit `.env` or private keys.

## Problems

| Symptom | Do |
|---|---|
| "Port 8080 is already in use" | `.\scripts\stop.ps1`, or close the other server window |
| Server did not start | read `scripts\.run\server.log` |
| "Can't reach the server" in the app | check the address; with `-Usb`, replug and run `stop.ps1` then `start.ps1 -Usb` |
| Install says another key signed the app | the script prints the uninstall command; it erases that app's data |
| App build fails with a network error | run it again |
| Phones do not see each other | Bluetooth, Wi-Fi and location on; permissions allowed; battery saver off |
| Old test harness | `install.ps1` stops it, because one phone must not run two mesh engines. Open it and start it again if needed |

Debug builds only: plain `http` is blocked in release builds. This is a lab setup, not safe for public use
(see [the validation report](stage1/validation-report.md)).
