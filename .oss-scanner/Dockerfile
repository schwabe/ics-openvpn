# Build environment for the Anthropic OSS scanner (https://red.anthropic.com/oss-scanner/).
#
# The scanner builds this file with the repository checkout as the build context.
# Network access exists only while this file builds, so everything a later offline
# build or test run needs (JDK, Android SDK/NDK, submodules, Gradle distribution,
# Maven dependencies, Robolectric runtime jars) is fetched here.
#
# The scanner clones the repository with a plain "git clone" (no submodules), has
# 45 minutes from the start of the clone to the finished image, and later works
# in /src offline with 2 CPUs and 8 GB of memory.
#
# Local test (needs Docker), from a checkout of https://github.com/anthropics/oss-scanner
# with projects/ics-openvpn/project.yaml in place:
#   tools/check ics-openvpn
# Do not "docker build" from a developer working tree: local.properties and old
# build output would end up in the image.

# Same JDK as .github/workflows/build.yaml (Temurin 25).
FROM eclipse-temurin:25-jdk

ENV DEBIAN_FRONTEND=noninteractive \
    ANDROID_HOME=/opt/android-sdk \
    ANDROID_SDK_ROOT=/opt/android-sdk \
    GRADLE_USER_HOME=/root/.gradle
ENV PATH="${PATH}:${ANDROID_HOME}/cmdline-tools/latest/bin:${ANDROID_HOME}/platform-tools"

# swig generates the OpenVPN 3 Java bindings; the rest is general build tooling.
RUN apt-get update && apt-get install -y --no-install-recommends \
      ca-certificates curl unzip git swig python3 build-essential file \
    && rm -rf /var/lib/apt/lists/*

# Android command line tools, with all SDK licences accepted so that the Android
# Gradle plugin can download the platform and build-tools versions it asks for.
ARG ANDROID_CMDLINE_TOOLS=13114758
RUN mkdir -p "${ANDROID_HOME}/cmdline-tools" \
    && curl -fsSL -o /tmp/cmdline-tools.zip \
         "https://dl.google.com/android/repository/commandlinetools-linux-${ANDROID_CMDLINE_TOOLS}_latest.zip" \
    && unzip -q /tmp/cmdline-tools.zip -d "${ANDROID_HOME}/cmdline-tools" \
    && mv "${ANDROID_HOME}/cmdline-tools/cmdline-tools" "${ANDROID_HOME}/cmdline-tools/latest" \
    && rm /tmp/cmdline-tools.zip \
    && (yes | sdkmanager --licenses >/dev/null || true)

# Same Gradle settings as CI: sign release builds with the debug key so that
# assemble*Release also works without the maintainer's keystores.
RUN mkdir -p "${GRADLE_USER_HOME}" \
    && printf 'icsopenvpnDebugSign=true\norg.gradle.jvmargs=-Xmx2048M\norg.gradle.daemon=false\n' \
         > "${GRADLE_USER_HOME}/gradle.properties"

# scanner contract: the checkout lives inside the image, at /src
COPY . /src
WORKDIR /src

# The native code (OpenVPN 2, OpenVPN 3, OpenSSL, asio, lz4, fmt, mbedtls) lives in
# git submodules, which the scanner's clone does not fetch. Fetch them at the
# commits this checkout pins, as CI does with "submodules: true". The relative
# URLs in .gitmodules resolve against origin, the GitHub URL the scanner cloned.
RUN git config --global --add safe.directory '*' \
    && test -e .git \
    && (git submodule update --init --depth 1 || git submodule update --init)

# Install the NDK version that main/build.gradle.kts pins and the CMake the
# native build uses.
RUN NDK_VERSION="$(sed -n 's/^[[:space:]]*ndkVersion[[:space:]]*=[[:space:]]*"\(.*\)".*/\1/p' main/build.gradle.kts)" \
    && test -n "${NDK_VERSION}" \
    && (yes | sdkmanager --install "ndk;${NDK_VERSION}" "cmake;3.22.1" "platform-tools" >/dev/null)

# Build the main flavour (UI, OpenVPN 2 + OpenVPN 3) as a debug build: native code
# is compiled without optimisation and with debug info for all four ABIs. The
# unstripped libraries end up under main/build/intermediates/, the APK under
# main/build/outputs/apk/. A failure here fails the image build.
RUN ./gradlew --stacktrace assembleUiOvpn23Debug

# Run the JVM unit tests (main/src/test, JUnit + Robolectric). This also puts the
# test dependencies into the Gradle and Maven caches for later offline runs. A
# failing test must not abort the image build.
RUN ./gradlew testUiOvpn23DebugUnitTest \
    || echo "WARNING: unit tests reported failures"

# Later runs have no network; make Gradle use the caches filled above. Remove this
# file when using the image with network access and changed dependencies.
RUN printf 'gradle.startParameter.isOffline = true\n' > "${GRADLE_USER_HOME}/init.gradle.kts"

# Prove that the offline setup works: this must succeed from the caches alone.
RUN ./gradlew assembleUiOvpn23Debug
