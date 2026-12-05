# KalMox

KalMox is a native Android app for managing **Proxmox VE** servers and clusters. It's written in Kotlin with Jetpack Compose and Material 3, and it talks straight to the Proxmox REST API (`/api2/json`). It uses no cloud services and collects no telemetry.

<p>
<img src="docs/screenshots/dashboard.png" width="200"> <img src="docs/screenshots/guests.png" width="200"> <img src="docs/screenshots/guest_summary.png" width="200"> <img src="docs/screenshots/node_summary.png" width="200">
</p>
<p>
<img src="docs/screenshots/ceph.png" width="200"> <img src="docs/screenshots/ha.png" width="200"> <img src="docs/screenshots/firewall.png" width="200"> <img src="docs/screenshots/create_vm.png" width="200">
</p>

## Download

Get the APK from [Releases](../../releases). Android 8.0 (API 26) or newer is required.

## Features

### Connections & security
- Multiple servers and clusters, each stored as its own profile
- Username/password login (PAM, PVE, LDAP, AD and other realms) or **API token** login
- **Two-factor authentication**: TOTP, Yubico OTP and recovery keys
- **Self-signed certificates**: on first connect the app shows the SHA-256 fingerprint, and once you trust it, it's pinned for that server
- **Cluster failover**: list extra node addresses, and the app switches to another node automatically if the current one is unreachable
- The app renews the ticket in the background and logs in again when a session expires
- Credentials are encrypted with a key held in the Android Keystore
- Optional app lock using biometrics or the device PIN/pattern

### Datacenter / cluster
- Dashboard: quorum, node and guest counts, cluster-wide CPU, memory and storage usage, HA status and recent tasks
- **High availability**: manager status, adding and removing resources, requested state, migrate and relocate, groups and rules
- **Backup jobs**: list, create, enable/disable, run now, delete, and a list of guests that no job covers
- **Replication**: job status, schedule now, enable/disable, create, delete
- **Pools**: create and delete pools, browse members, add and remove guests and storage
- **Users & permissions**: users (create, edit, enable/disable, change password, delete), API tokens (create and show the secret once, delete), groups, ACLs (add/remove), roles, and realms (sync LDAP/AD)
- **Firewall** at datacenter, node and guest level: rules (add, enable/disable, reorder, delete), options, aliases, IP sets, security groups and firewall logs
- **Ceph**: health checks, PG and usage summary, cluster flags (noout, noscrub, …), pools, monitors, and OSDs (in/out, scrub, deep scrub)
- Cluster log and cluster-wide task history with full task logs and a stop button

### Nodes
- Summary: CPU model and topology, kernel, PVE version, boot mode, subscription, load average, usage bars, DNS and timezone
- RRD performance charts (CPU, IO wait, load, memory, network, root FS) over hour, day, week, month or year
- Lists of guests on the node with quick power actions
- **Services**: start, stop, restart, reload
- **Network**: list interfaces, create bridges, bonds, VLANs and OVS bridges, delete, apply or revert pending changes
- **Disks**: physical disks with SMART data and wearout, ZFS pools, LVM VGs and LVM-thin pools
- **Updates**: refresh the package database, list upgradable packages with changelogs, and upgrade through the built-in shell
- Journal/syslog viewer
- Reboot, shutdown, Wake-on-LAN, bulk start/stop/migrate of guests
- **Node shell** (xterm.js / noVNC)

### Virtual machines & containers
- Searchable, filterable and sortable guest list with tags, HA state and lock indicators
- Power: start, shutdown, reboot, stop, reset, pause, resume
- **Console**: noVNC for VMs, xterm.js or noVNC for containers
- Summary: live usage, uptime, HA state, guest-agent OS info and IP addresses, notes and RRD charts
- **Config**: view everything, edit common resources (cores, sockets, memory, balloon, CPU type, boot order, onboot, protection, tags…), set or remove any option by key, resize disks, and see pending changes
- **Snapshots**: take snapshots (optionally including RAM), roll back, edit descriptions, delete
- **Backups**: back up now (storage, mode, compression, notes, protected), restore over the guest, protect or unprotect, delete
- Migrate (live, with local disks or restart mode), clone (full or linked, to another node or storage), convert to template, add to or remove from HA, delete with purge
- **Create VM** wizard (ISO, OS type, SeaBIOS/UEFI with EFI and TPM disks, CPU, memory, disk, bridge/VLAN) and **create container** wizard (template, password or SSH keys, unprivileged, nesting, resources, static IP or DHCP)

### Storage
- Per-node storage usage and content browser (ISO, templates, backups, disk images)
- Download ISOs and templates from a URL, with checksum verification
- Download container templates from the Proxmox appliance list
- Restore a backup to a new guest, protect backups, delete volumes

## Notes
- The console uses Proxmox's own noVNC/xterm.js pages inside a WebView, so it needs **password** login. API tokens can't open console sessions.
- An API token only has the permissions you grant it. A token created with privilege separation needs its own ACL entries.

## Building

```bash
./gradlew :app:assembleDebug          # debug APK
./gradlew :app:testDebugUnitTest      # API client tests + Robolectric UI tests against a fake PVE API
```

To build a signed release, put a `keystore.properties` file in the project root:

```
storeFile=/path/to/kalmox-release.jks
storePassword=...
keyAlias=kalmox
keyPassword=...
```

Then run `./gradlew :app:assembleRelease`. Without that file, the release build is signed with the debug key.

### CI
`.github/workflows/build.yml` runs the tests and builds the APK on every push. When you push a `v*` tag, it publishes a GitHub release. To sign CI builds, add these repository secrets: `KALMOX_KEYSTORE_B64` (the keystore, base64-encoded), `KALMOX_KEYSTORE_PASSWORD`, `KALMOX_KEY_ALIAS` and `KALMOX_KEY_PASSWORD`.
