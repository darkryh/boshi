# JVM or native builds

For an x86-64 Linux server, the ready-made `boshi-app-linux-x64` on the GitHub releases page is already a native build; production-setup.md step 5 shows how to download and verify it. Build yourself for other systems, or to run changes of your own.

Boshi runs two ways. Both behave the same and read the same settings.

| | JVM | Native (GraalVM) |
| --- | --- | --- |
| Server needs | Java 25 | Nothing extra |
| Startup | A few seconds | Well under a second |
| Memory | Higher | Lower |
| Build time | About a minute | Several minutes, lots of RAM |
| Best for | Trying things, small servers with Java | Production servers |

## JVM build

Needs JDK 25 on the path.

```sh
./gradlew :boshi-server:boshi-app:installDist
boshi-server/boshi-app/build/install/boshi-app/bin/boshi-app
```

Copy the whole `boshi-server/boshi-app/build/install/boshi-app/` folder to the server. `./gradlew :boshi-server:boshi-app:run` also starts it straight from the source tree.

## Native build

Needs:

- **GraalVM 25** with Native Image (the `native-image` command). Set `GRAALVM_HOME` to its folder.
- **A C toolchain**: `build-essential` and `zlib1g-dev` on Debian/Ubuntu, Xcode command line tools on macOS.
- **Memory:** the build is heavy. Plan for 8 GB of RAM or more; on smaller machines add swap or build elsewhere.

```sh
export GRAALVM_HOME=/path/to/graalvm-25
./run.sh app        # builds, then starts the native application
```

`./run.sh app` builds and immediately starts Boshi with the current shell's settings. To only build:

```sh
JAVA_HOME=$GRAALVM_HOME ./gradlew :boshi-server:boshi-app:nativeCompile
# Output: boshi-server/boshi-app/build/native/nativeCompile/boshi-app
```

The executable only runs on the same operating system and CPU type it was built on. A build on a Mac won't run on a Linux VPS. Build on a Linux machine of the same CPU type as the server (usually x86-64), in a Linux VM or container, or on the server itself if it has enough memory. For servers with older CPUs, build with `NATIVE_IMAGE_OPTIONS="-march=compatibility"`.

Copy the single `boshi-app` file to the server (for example `/opt/boshi/boshi-app`) and make it executable. Native Boshi still needs PostgreSQL and the same settings file.

## The local preview, natively

```sh
./run.sh preview          # native preview (needs GraalVM)
./run.sh jvm-preview      # same thing on the JVM
```

Both start a throwaway database in Docker and a fake mail server, and serve the demo page on `http://127.0.0.1:8181`.

## Checking a build before deploying

```sh
./gradlew :boshi-server:boshi-app:nativeCompile :boshi-server:boshi-demo:nativeCompile
python3 scripts/ci/native-smoke.py
```

The smoke test starts each executable against a disposable database and a local mail sink, sends test mail and checks DKIM signing, backups and restarts. It needs Docker and OpenSSL. `NATIVE_SMOKE_OK app` means the build is good.
