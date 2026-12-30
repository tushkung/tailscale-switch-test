# tailscale-switch-test

A small Android app, **TS Switch**: it asks the Tailscale app to connect while one of the apps you chose is in
front, and to disconnect when it no longer is, so that a VPN is not left on for apps that refuse to work with one.
It can also connect while the screen is off and the phone is charging, for backups.

- Uses Tailscale's own `CONNECT_VPN` / `DISCONNECT_VPN` broadcasts.
- Needs "Usage access" to know which app is in front. Nothing leaves the phone; the app has no internet permission.
- Never closes a tunnel it did not open.
