package com.kalmox.app

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.RecordedRequest
import kotlin.math.sin

/** A small fake of the Proxmox VE API with a 3-node cluster for UI tests. */
class FakePve : Dispatcher() {
    private val now = 1764900000L

    private fun rrd(node: Boolean): String = (0 until 70).joinToString(",", "[", "]") { i ->
        val t = now - (70 - i) * 60
        val cpu = 0.15 + 0.1 * sin(i / 6.0)
        if (node) """{"time":$t,"cpu":$cpu,"iowait":${cpu / 8},"loadavg":${1.2 + sin(i / 9.0)},"maxcpu":16,"memtotal":68719476736,"memused":${30e9 + 4e9 * sin(i / 10.0)},"netin":${300000 + 200000 * sin(i / 4.0)},"netout":${150000 + 90000 * sin(i / 5.0)},"rootused":24000000000,"roottotal":100000000000}"""
        else """{"time":$t,"cpu":$cpu,"maxcpu":4,"mem":${2.1e9 + 3e8 * sin(i / 7.0)},"maxmem":4294967296,"netin":${120000 + 80000 * sin(i / 4.0)},"netout":${60000 + 50000 * sin(i / 3.0)},"diskread":${50000 + 40000 * sin(i / 5.0)},"diskwrite":${90000 + 70000 * sin(i / 6.0)}}"""
    }

    private val guests = """
        {"id":"qemu/100","type":"qemu","vmid":100,"name":"web-frontend","node":"pve1","status":"running","cpu":0.123,"maxcpu":4,"mem":2147483648,"maxmem":4294967296,"disk":0,"maxdisk":34359738368,"uptime":864000,"tags":"prod;web","hastate":"started","template":0},
        {"id":"qemu/101","type":"qemu","vmid":101,"name":"postgres-db","node":"pve2","status":"running","cpu":0.41,"maxcpu":8,"mem":12884901888,"maxmem":17179869184,"uptime":2592000,"tags":"prod;db","template":0},
        {"id":"qemu/102","type":"qemu","vmid":102,"name":"win11-desktop","node":"pve1","status":"stopped","cpu":0,"maxcpu":4,"mem":0,"maxmem":8589934592,"uptime":0,"template":0},
        {"id":"qemu/9000","type":"qemu","vmid":9000,"name":"debian12-template","node":"pve1","status":"stopped","maxmem":2147483648,"template":1},
        {"id":"lxc/200","type":"lxc","vmid":200,"name":"pihole","node":"pve2","status":"running","cpu":0.02,"maxcpu":1,"mem":134217728,"maxmem":536870912,"uptime":1209600,"tags":"dns","template":0},
        {"id":"lxc/201","type":"lxc","vmid":201,"name":"nginx-proxy","node":"pve3","status":"stopped","cpu":0,"maxcpu":2,"mem":0,"maxmem":1073741824,"template":0,"lock":"backup"}
    """.trimIndent()
    private val nodes = """
        {"id":"node/pve1","type":"node","node":"pve1","status":"online","cpu":0.18,"maxcpu":16,"mem":34359738368,"maxmem":68719476736,"disk":24000000000,"maxdisk":100000000000,"uptime":3456000},
        {"id":"node/pve2","type":"node","node":"pve2","status":"online","cpu":0.62,"maxcpu":16,"mem":55834574848,"maxmem":68719476736,"disk":31000000000,"maxdisk":100000000000,"uptime":3456000},
        {"id":"node/pve3","type":"node","node":"pve3","status":"offline","maxcpu":8,"maxmem":34359738368}
    """.trimIndent()
    private val storages = """
        {"id":"storage/pve1/local","type":"storage","storage":"local","node":"pve1","status":"available","plugintype":"dir","content":"iso,vztmpl,backup","disk":24000000000,"maxdisk":100000000000,"shared":0},
        {"id":"storage/pve1/local-lvm","type":"storage","storage":"local-lvm","node":"pve1","status":"available","plugintype":"lvmthin","content":"images,rootdir","disk":180000000000,"maxdisk":800000000000,"shared":0},
        {"id":"storage/pve1/ceph-vm","type":"storage","storage":"ceph-vm","node":"pve1","status":"available","plugintype":"rbd","content":"images,rootdir","disk":2400000000000,"maxdisk":6000000000000,"shared":1},
        {"id":"storage/pve2/ceph-vm","type":"storage","storage":"ceph-vm","node":"pve2","status":"available","plugintype":"rbd","content":"images,rootdir","disk":2400000000000,"maxdisk":6000000000000,"shared":1},
        {"id":"storage/pve2/local","type":"storage","storage":"local","node":"pve2","status":"available","plugintype":"dir","content":"iso,vztmpl,backup","disk":31000000000,"maxdisk":100000000000,"shared":0},
        {"id":"storage/pve3/local","type":"storage","storage":"local","node":"pve3","status":"unknown","plugintype":"dir","content":"iso,vztmpl,backup","shared":0}
    """.trimIndent()

    private val upid1 = "UPID:pve1:0001A2B3:0ABCDEF0:6750A1B2:qmstart:100:root@pam:"
    private val upid2 = "UPID:pve2:0001A2B4:0ABCDEF1:6750A0B2:vzdump:101:root@pam:"
    private val tasks = """
        {"upid":"$upid1","node":"pve1","type":"qmstart","id":"100","user":"root@pam","starttime":${now - 120},"endtime":${now - 118},"status":"OK"},
        {"upid":"$upid2","node":"pve2","type":"vzdump","id":"101","user":"root@pam","starttime":${now - 3600},"endtime":${now - 3000},"status":"OK"},
        {"upid":"UPID:pve1:0001A2B5:0ABCDEF2:6750A0C2:qmigrate:102:root@pam:","node":"pve1","type":"qmigrate","id":"102","user":"root@pam","starttime":${now - 7200},"endtime":${now - 7100},"status":"migration aborted"},
        {"upid":"UPID:pve2:0001A2B6:0ABCDEF3:6750A0D2:aptupdate::root@pam:","node":"pve2","type":"aptupdate","id":"","user":"root@pam","starttime":${now - 30}}
    """.trimIndent()

    private val fixtures: Map<String, String> = mapOf(
        "/version" to """{"version":"8.3.2","release":"8.3","repoid":"3e76eec2"}""",
        "/cluster/status" to """[{"type":"cluster","id":"cluster","name":"homelab","quorate":1,"version":7,"nodes":3},
            {"type":"node","name":"pve1","online":1,"local":1,"ip":"10.0.0.11"},{"type":"node","name":"pve2","online":1,"ip":"10.0.0.12"},{"type":"node","name":"pve3","online":0,"ip":"10.0.0.13"}]""",
        "/cluster/tasks" to "[$tasks]",
        "/cluster/ha/status/current" to """[{"id":"quorum","type":"quorum","status":"OK","quorate":1},{"id":"master","type":"master","node":"pve1","status":"pve1 (active, Fri Dec  5 10:00:00 2025)"},
            {"id":"lrm:pve1","type":"lrm","node":"pve1","status":"pve1 (active, Fri Dec  5 10:00:00 2025)"},{"id":"service:vm:100","type":"service","sid":"vm:100","node":"pve1","state":"started","request_state":"started"}]""",
        "/cluster/ha/resources" to """[{"sid":"vm:100","state":"started","max_restart":1,"max_relocate":1,"comment":"frontend","type":"vm"}]""",
        "/cluster/ha/groups" to """[{"group":"prefer-pve1","nodes":"pve1:2,pve2:1","restricted":0,"nofailback":0}]""",
        "/nodes" to """[{"node":"pve1","status":"online"},{"node":"pve2","status":"online"},{"node":"pve3","status":"offline"}]""",
        "/nodes/pve1/status" to """{"uptime":3456000,"loadavg":["1.21","1.05","0.98"],"cpu":0.18,"wait":0.004,"pveversion":"pve-manager/8.3.2/3e76eec21c4a14a7","kversion":"Linux 6.8.12-5-pve",
            "current-kernel":{"release":"6.8.12-5-pve"},"boot-info":{"mode":"efi","secureboot":0},"cpuinfo":{"model":"AMD Ryzen 9 5950X 16-Core Processor","cpus":32,"sockets":1,"cores":16,"mhz":"3400"},
            "memory":{"used":34359738368,"total":68719476736,"free":34359738368},"swap":{"used":0,"total":8589934592},"rootfs":{"used":24000000000,"total":100000000000},"ksm":{"shared":1073741824}}""",
        "/nodes/pve1/subscription" to """{"status":"notfound"}""",
        "/nodes/pve1/dns" to """{"search":"lan","dns1":"10.0.0.1","dns2":"1.1.1.1"}""",
        "/nodes/pve1/time" to """{"timezone":"Europe/London","time":$now}""",
        "/nodes/pve1/rrddata" to rrd(true),
        "/nodes/pve1/qemu/100/rrddata" to rrd(false),
        "/nodes/pve1/qemu/100/status/current" to """{"vmid":100,"name":"web-frontend","status":"running","qmpstatus":"running","cpu":0.123,"cpus":4,"mem":2147483648,"maxmem":4294967296,"maxdisk":34359738368,
            "netin":9876543210,"netout":1234567890,"diskread":5555555555,"diskwrite":3333333333,"uptime":864000,"agent":1,"ha":{"managed":1,"state":"started"},"running-qemu":"9.0.2","running-machine":"pc-q35-9.0+pve0"}""",
        "/nodes/pve1/qemu/100/config" to """{"name":"web-frontend","cores":4,"sockets":1,"memory":"4096","cpu":"x86-64-v2-AES","ostype":"l26","agent":"1","onboot":1,"boot":"order=scsi0;ide2;net0",
            "scsi0":"local-lvm:vm-100-disk-0,iothread=1,size=32G","ide2":"none,media=cdrom","net0":"virtio=BC:24:11:AA:BB:CC,bridge=vmbr0,firewall=1","scsihw":"virtio-scsi-single","tags":"prod;web",
            "description":"Public web frontend (nginx + app).","digest":"abc","unused0":"local-lvm:vm-100-disk-1"}""",
        "/nodes/pve1/qemu/100/pending" to """[{"key":"memory","value":"4096","pending":"8192"}]""",
        "/nodes/pve1/qemu/100/snapshot" to """[{"name":"before-upgrade","snaptime":${now - 86400 * 3},"description":"pre 8.3 upgrade","vmstate":1},{"name":"current","parent":"before-upgrade","running":1}]""",
        "/nodes/pve1/qemu/100/agent/network-get-interfaces" to """{"result":[{"name":"lo","ip-addresses":[{"ip-address":"127.0.0.1","prefix":8}]},{"name":"ens18","hardware-address":"bc:24:11:aa:bb:cc","ip-addresses":[{"ip-address":"10.0.0.50","prefix":24,"ip-address-type":"ipv4"},{"ip-address":"fe80::1","prefix":64}]}]}""",
        "/nodes/pve1/qemu/100/agent/get-osinfo" to """{"result":{"pretty-name":"Debian GNU/Linux 12 (bookworm)","kernel-release":"6.1.0-28-amd64"}}""",
        "/nodes/pve1/storage" to """[{"storage":"local","type":"dir","content":"iso,vztmpl,backup","active":1,"enabled":1},{"storage":"local-lvm","type":"lvmthin","content":"images,rootdir","active":1,"enabled":1}]""",
        "/nodes/pve1/storage/local/status" to """{"type":"dir","content":"iso,vztmpl,backup","shared":0,"active":1,"used":24000000000,"total":100000000000,"avail":76000000000}""",
        "/nodes/pve1/storage/local/content" to """[{"volid":"local:iso/debian-12.8.0-amd64-netinst.iso","content":"iso","format":"iso","size":661651456,"ctime":${now - 864000}},
            {"volid":"local:vztmpl/debian-12-standard_12.7-1_amd64.tar.zst","content":"vztmpl","format":"tzst","size":126164890,"ctime":${now - 964000}},
            {"volid":"local:backup/vzdump-qemu-100-2025_12_04-02_00_01.vma.zst","content":"backup","format":"vma.zst","size":4294967296,"vmid":100,"ctime":${now - 86400},"notes":"web-frontend","subtype":"qemu","verification":{"state":"ok"}},
            {"volid":"local:backup/vzdump-qemu-100-2025_12_03-02_00_01.vma.zst","content":"backup","format":"vma.zst","size":4194967296,"vmid":100,"ctime":${now - 172800},"notes":"web-frontend","protected":1,"subtype":"qemu"}]""",
        "/nodes/pve1/services" to """[{"service":"pveproxy","name":"pveproxy","desc":"PVE API Proxy Server","state":"running","active-state":"active","unit-state":"enabled"},
            {"service":"pvedaemon","name":"pvedaemon","desc":"PVE API Daemon","state":"running","active-state":"active","unit-state":"enabled"},
            {"service":"corosync","name":"corosync","desc":"Corosync Cluster Engine","state":"running","active-state":"active","unit-state":"enabled"},
            {"service":"pve-ha-lrm","name":"pve-ha-lrm","desc":"PVE Local HA Resource Manager Daemon","state":"running","active-state":"active","unit-state":"enabled"},
            {"service":"postfix","name":"postfix","desc":"Postfix Mail Transport Agent","state":"dead","active-state":"inactive","unit-state":"disabled"}]""",
        "/nodes/pve1/network" to """[{"iface":"eno1","type":"eth","active":1,"autostart":1,"method":"manual"},{"iface":"vmbr0","type":"bridge","active":1,"autostart":1,"cidr":"10.0.0.11/24","gateway":"10.0.0.1","bridge_ports":"eno1","comments":"LAN"},
            {"iface":"vmbr1","type":"bridge","active":0,"autostart":1,"bridge_ports":"none","bridge_vlan_aware":1}]""",
        "/nodes/pve1/disks/list" to """[{"devpath":"/dev/nvme0n1","model":"Samsung SSD 980 PRO 1TB","serial":"S5GXNX0R123456","size":1000204886016,"type":"nvme","health":"PASSED","wearout":97,"used":"LVM"},
            {"devpath":"/dev/sda","model":"WDC WD40EFRX","serial":"WD-WCC4E1234567","size":4000787030016,"type":"hdd","health":"PASSED","wearout":"N/A","used":"ZFS"}]""",
        "/nodes/pve1/disks/zfs" to """[{"name":"tank","size":3985729650688,"alloc":1200000000000,"free":2785729650688,"frag":4,"dedup":1.0,"health":"ONLINE"}]""",
        "/nodes/pve1/disks/lvm" to """{"leaf":0,"children":[{"name":"pve","size":999653638144,"free":16777216000,"leaf":0}]}""",
        "/nodes/pve1/disks/lvmthin" to """[{"vg":"pve","lv":"data","lv_size":816043786240,"used":180000000000,"metadata_size":8355053568,"metadata_used":120000000}]""",
        "/nodes/pve1/apt/update" to """[{"Package":"pve-manager","OldVersion":"8.3.1","Version":"8.3.2","Title":"Proxmox Virtual Environment Management Tools","Priority":"important"},
            {"Package":"proxmox-kernel-6.8","OldVersion":"6.8.12-4","Version":"6.8.12-5","Title":"Proxmox Kernel Image","Priority":"optional"}]""",
        "/nodes/pve1/journal" to """["s=abc;i=1","Dec 05 10:00:01 pve1 pvedaemon[1234]: <root@pam> successful auth for user 'root@pam'","Dec 05 10:00:05 pve1 pveproxy[2222]: worker 3333 started","Dec 05 10:01:00 pve1 systemd[1]: Starting pve-daily-update.service","s=abc;i=4"]""",
        "/nodes/pve1/tasks" to "[$tasks]",
        "/nodes/pve1/tasks/$upid1/status" to """{"upid":"$upid1","status":"stopped","exitstatus":"OK","user":"root@pam","starttime":${now - 120},"pid":107187,"node":"pve1","type":"qmstart","id":"100"}""",
        "/nodes/pve1/tasks/$upid1/log" to """[{"n":1,"t":"generating cloud-init ISO"},{"n":2,"t":"start VM 100: UPID:pve1:..."},{"n":3,"t":"TASK OK"}]""",
        "/cluster/backup" to """[{"id":"backup-7b9e0f3a-1c2d","type":"vzdump","schedule":"02:00","storage":"local","all":1,"exclude":"9000","mode":"snapshot","compress":"zstd","enabled":1,"next-run":${now + 50000},"comment":"Nightly all guests"},
            {"id":"backup-weekly","type":"vzdump","schedule":"sat 03:00","storage":"local","vmid":"101,200","mode":"stop","enabled":0}]""",
        "/cluster/backup-info/not-backed-up" to """[{"vmid":9000,"name":"debian12-template","type":"qemu"}]""",
        "/storage" to """[{"storage":"local","content":"iso,vztmpl,backup","type":"dir"},{"storage":"local-lvm","content":"images,rootdir","type":"lvmthin"}]""",
        "/cluster/replication" to """[{"id":"101-0","guest":101,"target":"pve1","schedule":"*/15","type":"local","jobnum":0}]""",
        "/nodes/pve2/replication" to """[{"id":"101-0","guest":101,"target":"pve1","last_sync":${now - 300},"next_sync":${now + 600},"duration":4.2,"fail_count":0}]""",
        "/pools" to """[{"poolid":"production","comment":"Prod workloads"},{"poolid":"lab"}]""",
        "/pools/production" to """{"members":[{"type":"qemu","vmid":100,"name":"web-frontend","node":"pve1","status":"running","id":"qemu/100"},{"type":"storage","storage":"ceph-vm","node":"pve1","id":"storage/pve1/ceph-vm","status":"available"}]}""",
        "/access/users" to """[{"userid":"root@pam","enable":1,"expire":0,"firstname":"","email":"admin@example.com","tokens":[{"tokenid":"kalmox"}]},
            {"userid":"alice@pve","enable":1,"firstname":"Alice","lastname":"Ng","groups":"admins","email":"alice@example.com"},{"userid":"bob@pve","enable":0,"comment":"contractor"}]""",
        "/access/groups" to """[{"groupid":"admins","users":"alice@pve","comment":"Administrators"}]""",
        "/access/acl" to """[{"path":"/","type":"group","ugid":"admins","roleid":"Administrator","propagate":1},{"path":"/vms/100","type":"user","ugid":"bob@pve","roleid":"PVEVMUser","propagate":1}]""",
        "/access/roles" to """[{"roleid":"Administrator","special":1,"privs":"Sys.Audit,Sys.Modify,VM.Allocate"},{"roleid":"PVEAuditor","special":1,"privs":"Sys.Audit,VM.Audit,Datastore.Audit"}]""",
        "/access/domains" to """[{"realm":"pam","type":"pam","comment":"Linux PAM standard authentication"},{"realm":"pve","type":"pve","comment":"Proxmox VE authentication server"},{"realm":"corp","type":"ad","comment":"Active Directory"}]""",
        "/cluster/log" to """[{"time":${now - 30},"node":"pve1","user":"root@pam","tag":"pvedaemon","pri":6,"msg":"<root@pam> starting task qmstart:100"},{"time":${now - 600},"node":"pve2","user":"root@pam","tag":"pve-ha-lrm","pri":3,"msg":"service 'vm:101' - unable to read status"}]""",
        "/nodes/pve1/ceph/status" to """{"health":{"status":"HEALTH_WARN","checks":{"OSDMAP_FLAGS":{"severity":"HEALTH_WARN","summary":{"message":"noout flag(s) set"}}}},
            "pgmap":{"num_pgs":129,"bytes_used":2400000000000,"bytes_total":6000000000000,"read_bytes_sec":4500000,"write_bytes_sec":12000000,"pgs_by_state":[{"state_name":"active+clean","count":129}]},
            "osdmap":{"num_osds":6,"num_up_osds":6,"num_in_osds":6},"monmap":{"mons":[{"name":"pve1"},{"name":"pve2"},{"name":"pve3"}]}}""",
        "/nodes/pve1/ceph/pool" to """[{"pool_name":"ceph-vm","size":3,"min_size":2,"pg_num":128,"crush_rule_name":"replicated_rule","bytes_used":2400000000000,"percent_used":0.4}]""",
        "/nodes/pve1/ceph/osd" to """{"root":{"name":"default","type":"root","children":[{"name":"pve1","type":"host","children":[{"id":0,"name":"osd.0","type":"osd","status":"up","in":1,"crush_weight":1.82,"device_class":"ssd","percent_used":38.5},{"id":1,"name":"osd.1","type":"osd","status":"up","in":1,"crush_weight":1.82,"device_class":"ssd","percent_used":41.2}]}]}}""",
        "/nodes/pve1/ceph/mon" to """[{"name":"pve1","host":"pve1","addr":"10.0.0.11:6789/0","quorum":1},{"name":"pve2","host":"pve2","addr":"10.0.0.12:6789/0","quorum":1}]""",
        "/cluster/ceph/flags" to """[{"name":"noout","description":"OSDs will not automatically be marked out after the configured interval.","value":1},{"name":"noscrub","description":"Scrubbing is disabled.","value":0}]""",
        "/cluster/firewall/rules" to """[{"pos":0,"type":"in","action":"ACCEPT","enable":1,"macro":"SSH","source":"10.0.0.0/24","comment":"admin ssh"},{"pos":1,"type":"in","action":"ACCEPT","enable":1,"proto":"tcp","dport":"8006"},{"pos":2,"type":"in","action":"DROP","enable":0,"source":"+blocklist"}]""",
        "/cluster/firewall/options" to """{"enable":1,"policy_in":"DROP","policy_out":"ACCEPT","ebtables":1}""",
        "/cluster/firewall/aliases" to """[{"name":"lan","cidr":"10.0.0.0/24","comment":"home LAN"}]""",
        "/cluster/firewall/ipset" to """[{"name":"blocklist","comment":"bad actors"}]""",
        "/cluster/firewall/groups" to """[{"group":"webserver","comment":"HTTP/HTTPS"}]""",
        "/cluster/nextid" to "\"103\"",
    )

    override fun dispatch(request: RecordedRequest): MockResponse {
        val url = request.requestUrl!!
        val path = url.encodedPath.removePrefix("/api2/json").let { java.net.URLDecoder.decode(it, "UTF-8") }
        if (path == "/access/ticket") return ok("""{"username":"root@pam","ticket":"PVE:root@pam:6750A1B2::sig","CSRFPreventionToken":"6750A1B2:csrf"}""")
        if (path == "/cluster/resources") {
            val body = when (url.queryParameter("type")) {
                "vm" -> "[$guests]"; "node" -> "[$nodes]"; "storage" -> "[$storages]"
                else -> "[$nodes,$guests,$storages]"
            }
            return ok(body)
        }
        if (path.startsWith("/nodes/pve1/network") && url.queryParameter("type") == "any_bridge")
            return ok("""[{"iface":"vmbr0","type":"bridge"},{"iface":"vmbr1","type":"bridge"}]""")
        if (path == "/nodes/pve1/storage/local/content" && url.queryParameter("content") != null) {
            val c = url.queryParameter("content")
            val all = fixtures.getValue(path)
            val items = Regex("\\{\"volid\"[^\\n]*?\"content\":\"([a-z]+)\"[^\\n]*\\}").findAll(all)
                .filter { it.groupValues[1] == c }.map { it.value.trimEnd(',', ']') }.toList()
            return ok(items.joinToString(",", "[", "]"))
        }
        if (path.matches(Regex("/nodes/[^/]+/tasks/UPID:[^/]*:test:[^/]*/status")))
            return ok("""{"status":"stopped","exitstatus":"OK","starttime":$now}""")
        if (request.method != "GET") return ok("\"UPID:pve1:00000001:00000001:6750A1B2:test::root@pam:\"")
        return fixtures[path]?.let { ok(it) } ?: ok("[]")
    }

    private fun ok(data: String) = MockResponse().setHeader("Content-Type", "application/json").setBody("""{"data":$data}""")
}
