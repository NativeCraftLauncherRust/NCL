# SPDX-License-Identifier: GPL-2.0-or-later
FROM eclipse-temurin:8-jre-noble AS java
FROM debian:trixie-slim AS dependencies
RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates curl unzip
COPY prepare.sh /build/prepare.sh
RUN bash /build/prepare.sh

FROM eclipse-temurin:8-jdk-noble AS agent
COPY --from=dependencies /build/lib /build/lib
COPY image/FrameAgent.java image/Present.java image/Direct.java image/Monitor.java image/Transfers.java image/Uploads.java image/NativeState.java image/MetalOnly.java /build/
WORKDIR /build
RUN curl -fsSL --retry 3 https://repo.maven.apache.org/maven2/org/ow2/asm/asm/9.7.1/asm-9.7.1.jar -o asm.jar && \
    echo "8cadd43ac5eb6d09de05faecca38b917a040bb9139c7edeb4cc81c740b713281  asm.jar" | sha256sum -c - && \
    javac -cp 'asm.jar:lib/*' -d . FrameAgent.java Present.java Direct.java Monitor.java Transfers.java Uploads.java NativeState.java MetalOnly.java && \
    printf 'Premain-Class: ncl.FrameAgent\nClass-Path: asm.jar\n\n' > manifest && jar cfm ncl-agent.jar manifest ncl

FROM debian:trixie-slim AS bridge
RUN apt-get update && apt-get install -y --no-install-recommends gcc libc6-dev libdrm-dev libgl-dev
COPY --from=agent /opt/java/openjdk/include/ /jdk/
COPY image/ncl_wire.h image/ncl_present.c image/ncl_drm.h image/ncl_stream.h /build/
RUN gcc -std=c11 -O2 -Wall -Wextra -Werror -I/usr/include/libdrm -I/jdk -I/jdk/linux -shared -fPIC /build/ncl_present.c -o /libNCLPresent.so
COPY image/ncl_probe.c image/ncl_gl.h image/ncl_gl.c image/ncl_platform.h image/ncl_demo.c /build/
RUN gcc -std=c11 -O2 -Wall -Wextra -Werror -shared -fPIC /build/ncl_gl.c -lm -o /libNCLGL.so
RUN gcc -std=c11 -O2 -Wall -Wextra -Werror -I/usr/include/libdrm /build/ncl_probe.c /build/ncl_demo.c \
    -L/ -lNCLGL -Wl,-rpath,'$ORIGIN' -o /ncl-probe

FROM debian:trixie-slim AS guest
ENV DEBIAN_FRONTEND=noninteractive
RUN apt-get update && apt-get install -y --no-install-recommends \
    systemd-sysv e2fsprogs python3-tk libpam-systemd dbus-user-session udev kbd util-linux login \
    cage xwayland xkb-data libgl1-mesa-dri libegl-mesa0 libglx-mesa0 \
    libgl1 libegl1 mesa-vulkan-drivers libvulkan1 libgbm1 libinput10 \
    libx11-6 libxcursor1 libxrandr2 libxinerama1 libxi6 libxxf86vm1 \
    libxtst6 libxrender1 libxext6 libxss1 fonts-dejavu-core fontconfig \
    libasound2t64 pulseaudio ca-certificates zlib1g libjpeg62-turbo && \
    apt-get clean && rm -rf /var/lib/apt/lists/* && \
    useradd -m -s /bin/bash -G input,video,render,audio uml && \
    systemctl mask getty@tty1.service getty@tty0.service && \
    truncate -s 0 /etc/machine-id
COPY --from=bridge /ncl-probe /libNCLGL.so /libNCLPresent.so /opt/ncl/
COPY --from=agent /build/ncl-agent.jar /build/asm.jar /opt/ncl/
COPY --from=java /opt/java/openjdk /opt/java/openjdk
COPY --from=dependencies /build/lib /opt/ncl/lib
COPY launch.sh libraries.txt image/start.sh image/disk.sh image/checksums.json image/launcher.py image/install_game.py image/login.py /opt/ncl/
COPY image/20-ncl.network /etc/systemd/network/20-ncl.network
COPY image/ncl.service /etc/systemd/system/ncl.service
RUN chmod 755 /opt/ncl/*.sh && systemctl enable systemd-networkd ncl.service && \
    test -x /usr/lib/systemd/systemd-networkd && test -x /usr/sbin/mkfs.ext4 && test -x /sbin/init && test -x /usr/bin/cage && test -x /usr/bin/Xwayland && \
    /opt/java/openjdk/bin/java -XshowSettings:properties -version >/tmp/jre 2>&1 && \
    grep 'java.specification.version = 1.8' /tmp/jre && grep 'os.arch = aarch64' /tmp/jre && \
    rm /tmp/jre && mkdir -p /mnt /dev /proc /sys /run /tmp && chmod 1777 /tmp

FROM debian:trixie-slim AS pack
RUN apt-get update && apt-get install -y --no-install-recommends erofs-utils
COPY --from=guest / /rootfs/
COPY image/pack.sh /tools/
ENTRYPOINT ["/bin/bash","/tools/pack.sh"]
