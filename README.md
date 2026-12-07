# SelyuxSMPCore

Satu plugin pengganti 4 plugin: GSit, n4tools, InteractiveChat, Gaia.
Ditulis ulang dari nol (bukan salinan kode aslinya). Target: Paper 1.21.x, Java 21.

## Cara tercepat: build otomatis di GitHub (tanpa install apa pun)
1. Buat repo GitHub baru, upload isi folder ini (termasuk `.github`).
2. Buka tab **Actions** -> workflow "Build selyuxsmpcore.jar" -> tunggu hijau.
3. Unduh artifact `selyuxsmpcore` -> di dalamnya ada `selyuxsmpcore.jar`.

## Cara build lokal (menghasilkan `selyuxsmpcore.jar`)
Windows: klik dua kali `build.bat`. Linux/Mac: `./build.sh`.
Butuh JDK 21 dan Maven, serta internet (untuk unduh Paper API & VaultAPI).

    mvn clean package

Hasil: `target/selyuxsmpcore.jar` -> taruh di folder `plugins/`.
Hapus jar lama (GSit, n4tools, InteractiveChat, Gaia) agar tidak bentrok (command /sit, /tools, /arena).

## Modul dan perintah
| Modul | Perintah | Catatan |
|---|---|---|
| Sit (GSit) | /sit, /lay, /crawl, klik-kanan tangga/slab | crawl keluar dengan shift |
| Tools (n4tools) | /tools give pickaxe <ukuran> [durasi] [pemain]; /tools give sellaxe <multiplier> [durasi] [pemain]; /tools reload | alias /n4tools; pakai worth.yml milikmu; butuh Vault untuk sellaxe |
| Chat (InteractiveChat) | ketik [item], [inv], [ender] di chat | hover item, klik untuk lihat isi |
| Arena (Gaia sederhana) | /arena pos1, pos2, create, save, reset, delete, list, tp, auto | snapshot blok, reset bertahap per tick |

Reload: `/selyuxcore reload`. Matikan modul lewat `modules:` di config.yml.

## Permission
selyux.admin, selyux.sit, selyux.sit.block, selyux.lay, selyux.crawl, selyux.tools.admin, selyux.arena.admin, selyux.arena.reset, selyux.chat.item/inv/ender/view

## Perbedaan dari plugin aslinya (jujur)
- Pose lay/crawl memakai trik client; hasilnya bisa sedikit beda antar versi. Atur `sit.y-offset` bila posisi duduk terasa terlalu tinggi/rendah.
- Arena menyimpan blok saja (bukan isi chest/tile entity/entity) dan tanpa WorldEdit/schematic.
- Chat: hanya [item], [inv], [ender]; belum ada placeholder lain, mention, atau emoji.
- Belum ada migrasi data dari plugin lama.
- Kode ini belum pernah dikompilasi/diuji di server (lingkungan pembuatnya tidak punya Paper API). Bila `mvn package` memunculkan error, kirim log-nya untuk diperbaiki.
