{
  description = "Development environment for mekanism-bm (Forge 1.20.1)";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";

  outputs = { self, nixpkgs }:
    let
      systems = [ "x86_64-linux" "aarch64-linux" ];
      eachSystem = nixpkgs.lib.genAttrs systems;
    in
    {
      devShells = eachSystem (system:
        let
          pkgs = import nixpkgs { inherit system; };
          graphicsLibs = with pkgs; [
            libglvnd
            mesa
            libX11
            libXext
            libXcursor
            libXrandr
            libXxf86vm
            libXi
            libXinerama
            libxkbcommon
            alsa-lib
            libpulseaudio
            flite
          ];
        in
        {
          default = pkgs.mkShell {
            packages = with pkgs; [
              jdk17
              gradle
              git
              xdotool
              imagemagick
              xvfb-run
            ] ++ graphicsLibs;

            JAVA_HOME = "${pkgs.jdk17}";

            shellHook = ''
              export PATH="$JAVA_HOME/bin:$PATH"
              export TMPDIR="''${GRADLE_USER_HOME:-$HOME/.gradle}/tmp"
              mkdir -p "$TMPDIR"
              # LWJGL/GLFW need libGLX plus Mesa's vendor libraries. On NixOS the
              # active GPU driver is exposed separately under /run/opengl-driver.
              export LD_LIBRARY_PATH="/run/opengl-driver/lib:${pkgs.lib.makeLibraryPath graphicsLibs}''${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
            '';
          };
        });
    };
}
