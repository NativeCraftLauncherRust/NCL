# SPDX-License-Identifier: GPL-2.0-or-later
FROM eclipse-temurin:8-jre-noble AS java
FROM debian:trixie-slim AS dependencies
RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates curl unzip
COPY prepare.sh /build/prepare.sh
RUN bash /build/prepare.sh

FROM debian:trixie-slim AS guest
ENV DEBIAN_FRONTEND=noninteractive
RUN apt-get update && apt-get install -y --no-install-recommends \
    systemd-sysv libpam-systemd dbus-user-session udev kbd util-linux login \
    cage xwayland xkb-data libgl1-mesa-dri libegl-mesa0 libglx-mesa0 \
    libgl1 libegl1 mesa-vulkan-drivers libvulkan1 libgbm1 libinput10 \
    libx11-6 libxcursor1 libxrandr2 libxinerama1 libxi6 libxxf86vm1 \
    libxtst6 libxrender1 libxext6 libxss1 fonts-dejavu-core fontconfig \
    libasound2t64 pulseaudio ca-certificates zlib1g libjpeg62-turbo && \
    apt-get clean && rm -rf /var/lib/apt/lists/* && \
    useradd -m -s /bin/bash -G input,video,render,audio uml && \
    systemctl mask getty@tty1.service getty@tty0.service && \
    truncate -s 0 /etc/machine-id
COPY --from=java /opt/java/openjdk /opt/java/openjdk
COPY --from=dependencies /build/lib /opt/ncl/lib
COPY launch.sh libraries.txt image/start.sh /opt/ncl/
COPY image/ncl.service /etc/systemd/system/ncl.service
RUN chmod 755 /opt/ncl/*.sh && systemctl enable ncl.service && \
    test -x /sbin/init && test -x /usr/bin/cage && test -x /usr/bin/Xwayland && \
    /opt/java/openjdk/bin/java -XshowSettings:properties -version >/tmp/jre 2>&1 && \
    grep 'java.specification.version = 1.8' /tmp/jre && grep 'os.arch = aarch64' /tmp/jre && \
    rm /tmp/jre && mkdir -p /opt/minecraft /dev /proc /sys /run /tmp && chmod 1777 /tmp

FROM debian:trixie-slim AS pack
RUN apt-get update && apt-get install -y --no-install-recommends erofs-utils python3
COPY --from=guest / /rootfs/
COPY image/pack.sh image/import.py image/checksums.json /tools/
ENTRYPOINT ["/bin/bash","/tools/pack.sh"]
