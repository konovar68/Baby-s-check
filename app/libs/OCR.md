# Offline OCR

`tesseract4android-4.9.0.aar` was built from the upstream 4.9.0 source archive at
https://github.com/adaptech-cz/Tesseract4Android/tree/4.9.0. The archive SHA-256 is
`bdf48ebf4bd84802f1578d2e4bc7a5b728b2d47387bc02f967be084a5678334a`.

The standard, non-OpenMP library uses the upstream `tesseract4android/src/main/cpp`
CMake project. It was built with NDK r27c, CMake 3.22.1, Ninja, CMake build type
`MinSizeRel`, `ANDROID_PLATFORM=android-26`, and
`ANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON` for `arm64-v8a`, `armeabi-v7a`,
`x86_64` and `x86`. Each architecture ships the stripped JPEG, PNG, Leptonica
and Tesseract libraries. The Java classes are the upstream wrapper compiled against
Android 35 and AndroidX annotations, with `BuildConfig.FLAVOR` set to `standard`.
The AAR SHA-256 is `46738aefb76e6aaa17c5505db85e3c70e10febc6de14b182a89c9d9b1793eb4d`.

Russian and English LSTM models in `src/main/assets/tessdata` are from
https://github.com/tesseract-ocr/tessdata_fast/tree/87416418657359cb625c412a48b6e1d6d41c29bd.
Third-party licenses are bundled with the app in `src/main/assets/ocr-notices`.
