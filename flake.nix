{
  description = "Glissend (Glissuite) Android build and emulator tools";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/93a9ed0a866099a230ed5146a5bb7d16fd5c9b14";

  outputs = { nixpkgs, ... }:
    let
      system = "x86_64-linux";
      pkgs = import nixpkgs {
        inherit system;
        config = {
          allowUnfree = true;
          android_sdk.accept_license = true;
        };
      };
      composeSdk = platform: emulator: pkgs.androidenv.composeAndroidPackages {
        platformVersions = [ platform ];
        buildToolsVersions = [ "36.0.0" ];
        platformToolsVersion = "37.0.1";
        cmdLineToolsVersion = "23.0";
        includeEmulator = emulator;
        includeSystemImages = emulator;
        systemImageTypes = [ "default" ];
        abiVersions = [ "x86_64" ];
      };
      sdk = (composeSdk "37.1" false).androidsdk;
      sdkRoot = "${sdk}/libexec/android-sdk";
    in {
      packages.${system} = {
        emulator-sdk = (composeSdk "36" true).androidsdk;
        emulator-sdk-33 = (composeSdk "33" true).androidsdk;
      };
      devShells.${system}.default = pkgs.mkShell {
        packages = [ pkgs.jdk17 sdk pkgs.python3 ];
        JAVA_HOME = "${pkgs.jdk17}";
        ANDROID_HOME = sdkRoot;
        GRADLE_OPTS = "-Dorg.gradle.project.android.aapt2FromMavenOverride=${sdkRoot}/build-tools/36.0.0/aapt2";
        shellHook = ''
          export GRADLE_USER_HOME="$PWD/.gradle-user-home"
          export ANDROID_USER_HOME="$PWD/.android"
          export ANDROID_AVD_HOME="$PWD/.android/avd"
          export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
          export PATH="${sdkRoot}/platform-tools:$PATH"
        '';
      };
    };
}
