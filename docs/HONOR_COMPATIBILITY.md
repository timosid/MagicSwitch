# HONOR ALI-NX1 · строгий профиль заблокирован

На физическом ALI-NX1 с Android 15 (API 35), SM6450, Adreno710v1 и прошивкой ALI-N21 9.0.0.226(C185E14R3P1) через ADB проверено ядро 5.10.236-android12-9-00006-g71f3aedc8b92-ab14427738. Данные относятся к этой версии ядра. Запуск Debian и графики на основном телефоне не проверялся.

| Источник | Наблюдение |
| --- | --- |
| getprop и getenforce | green, locked, flash.locked=1, verity enforcing, SELinux Enforcing |
| /proc/self/mounts оболочки | /, /system_ext, /vendor, /odm, /product — EROFS ro. Данные — F2FS |
| /proc/config.gz | NAMESPACES, NET_NS, UTS_NS, SECCOMP_FILTER, UNIX98_PTYS и TMPFS включены |
| /proc/config.gz | PID_NS, USER_NS, CGROUP_PIDS, SYSVIPC и POSIX_MQUEUE отключены |
| /proc/self/ns оболочки | видны mnt, net, uts. PID и IPC отсутствуют |

Отдельной строки CONFIG_IPC_NS нет. Оба механизма, от которых зависит эта опция в Linux 5.10, выключены. Это не отсутствие всех видов IPC. Binder и сокеты UNIX требуют собственных ограничений. Отключённый CONFIG_PID_NS уже достаточен для отказа строгого профиля независимо от временного UID 0.

Root Probe 0.5.3 отличает совпадение версии ядра от измерения на текущем запуске. Совпадение профиля не заменяет проверку. Состояние загрузки не доказывает успешную следующую загрузку. Отдельно установленный Lab не получает отчёт и не управляется Root Probe. На основном телефоне не запускайте Lab.
