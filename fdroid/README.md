# F-Droid build notes

Draft for the fdroiddata merge request (metadata/com.pepesantos.scontrino.yml). Not used by
the app build itself.

## Dependencies

- Tesseract4Android comes from JitPack and zxing-cpp from Maven Central. Both are trusted
  Maven repositories in the F-Droid Inclusion Policy, so neither needs building from source
  (the OCR app org.totschnig.ocr.tesseract ships Tesseract4Android from JitPack the same way).
- OpenCV is the exception: its native libraries are committed in `opencv/src/main/jniLibs`,
  and F-Droid rejects prebuilt binaries inside the source repo. The recipe deletes them and
  rebuilds them with `opencv/build-opencv.sh` from the OpenCV and KleidiCV sources, given as
  srclibs so the build downloads nothing.
- The script is reproducible: built in two different directories, the libraries are
  byte-identical (source paths are mapped with `-ffile-prefix-map`, and the build info and
  data-search paths OpenCV embeds are replaced with fixed text). This needs exactly NDK
  `29.0.14206865`; another NDK gives working but different binaries.

## Recipe

The versionCode is `baseVersionCode * 10` (`app/build.gradle.kts`; beta builds use `* 10 + 1`),
so version 1.0 is 10 and its changelog is `fastlane/metadata/android/<locale>/changelogs/10.txt`.

```yaml
Categories:
  - Finance Manager
  - Market & Price
  - Pass Wallet
  - Shopping List
License: TODO  # SPDX id, once the project has a LICENSE file
AuthorName: José Santos L.
SourceCode: https://github.com/josesantosl/Scontrino
IssueTracker: https://github.com/josesantosl/Scontrino/issues
Changelog: https://github.com/josesantosl/Scontrino/blob/HEAD/RoadMap.org

AutoName: Scontrino

RepoType: git
Repo: https://github.com/josesantosl/Scontrino.git

Builds:
  - versionName: '1.0'
    versionCode: 10
    commit: v1.0
    subdir: app
    sudo:
      - apt-get update
      - apt-get install -y cmake ninja-build python3
    srclibs:
      - OpenCV@4.14.0
      - KleidiCV@26.03
    scandelete:
      - opencv/src/main/jniLibs
    ndk: r29
    prebuild:
      - ABIS="arm64-v8a armeabi-v7a" OPENCV_SOURCE_DIR=$$OpenCV$$ KLEIDICV_SOURCE_DIR=$$KleidiCV$$
        ../opencv/build-opencv.sh
    gradle:
      - yes

AutoUpdateMode: Version
UpdateCheckMode: Tags
CurrentVersion: '1.0'
CurrentVersionCode: 10
```

AutoUpdateMode/UpdateCheckMode need a `v<versionName>` tag per release (`git tag v1.0`).

If fdroiddata doesn't have them yet, the srclibs go in `srclibs/OpenCV.yml` and
`srclibs/KleidiCV.yml`:

```yaml
RepoType: git
Repo: https://github.com/opencv/opencv.git
```

```yaml
RepoType: git
Repo: https://gitlab.arm.com/kleidi/kleidicv.git
```

## Before submitting

- Release is signed with the debug key for local testing (`app/build.gradle.kts`): remove that
  so F-Droid gets an unsigned release to sign.
- Keep `OPENCV_VERSION` / `KLEIDICV_VERSION` in the script and the srclib versions above in sync.
- Check that the F-Droid build server offers NDK r29; otherwise build with the closest one it has
  (`NDK_VERSION` in the script only sets the default path).
