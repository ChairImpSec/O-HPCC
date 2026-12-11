{
  description = "O-HPCC and application to various ciphers";

  inputs = {
    nixpkgs.url = "github:nixos/nixpkgs?ref=nixos-unstable";
    flake-parts.url = "github:hercules-ci/flake-parts";
    verif_msi_pp = {
      url = "github:quentin-meunier/verif_msi_pp";
      flake = false;
    };
  };

  outputs =
    inputs@{ flake-parts, ... }:
    flake-parts.lib.mkFlake { inherit inputs; } (
      top@{
        config,
        withSystem,
        moduleWithSystem,
        ...
      }:
      {
        systems = [
          "x86_64-linux"
        ];
        perSystem =
          {
            self',
            inputs',
            config,
            pkgs,
            ...
          }:
          {
            packages.verifmsi-wrapper = pkgs.stdenv.mkDerivation {
              pname = "verifmsi-wrapper";
              version = "0.1.0";

              src = ./verifmsi;

              enableParallelBuilding = true;

              # The build sandbox has no .git, so pass the revisions for the version output.
              makeFlags = [
                "VERIF_CLI_REV=${inputs.self.rev or inputs.self.dirtyRev or "unknown"}"
                "VERIFMSI_REV=${inputs.verif_msi_pp.rev}"
              ];

              nativeBuildInputs = [ pkgs.gnumake ];

              configurePhase = ''
                cp -rT ${inputs.verif_msi_pp} verif_msi_pp
                chmod -R +w verif_msi_pp
              '';

              installPhase = ''
                mkdir -p $out/bin
                cp build/verif $out/bin/verifmsi-wrapper
              '';
            };
            packages.compile = pkgs.writeShellApplication {
              name = "compile";
              runtimeInputs = [
                pkgs.sbt
              ];
              text = ''
                # sbt creates its boot socket below XDG_RUNTIME_DIR. Batch jobs often
                # inherit an inaccessible /run/user/<uid> from the submit node.
                if [[ -z "''${XDG_RUNTIME_DIR:-}" || ! -w "''${XDG_RUNTIME_DIR:-}" ]]; then
                  export XDG_RUNTIME_DIR="''${TMPDIR:-/tmp}"
                fi

                sbt 'runMain gadgets.hpc3_2.HPC3_2Syn'
                sbt 'runMain gadgets.hpc4.HPC4Syn'
                sbt 'runMain gadgets.hpcc.HPCCSyn'
                sbt 'runMain ciphers.present.PRESENTSyn'
                sbt 'runMain ciphers.midori.Midori64Syn'
                sbt 'runMain ciphers.prince.PRINCESyn'
                sbt 'runMain ciphers.skinny.SKINNY64Syn'

                echo "HPCC Performance Figures: "
                sbt 'runMain gadgets.hpcc.GenLatexTable'
                sbt 'runMain gadgets.hpcc.GenLatexTableNotion'
                sbt 'runMain gadgets.hpcc.GenLatexTableFields'
                echo "Cipher Performance Figures: "
                sbt 'runMain ciphers.GenLatexTable'
              '';
            };
            packages.simulate = pkgs.writeShellApplication {
                name = "simulate";
                runtimeInputs = [
                  pkgs.sbt
                  pkgs.verilator
                  pkgs.zlib
                  pkgs.zlib.dev
                  pkgs.libz
                  pkgs.libz.dev
                  pkgs.lz4.dev
                  pkgs.lz4.lib
                  pkgs.gnumake
                  pkgs.stdenv.cc
                ];
                text = ''
                    # sbt creates its boot socket below XDG_RUNTIME_DIR. Batch jobs often
                    # inherit an inaccessible /run/user/<uid> from the submit node.
                    if [[ -z "''${XDG_RUNTIME_DIR:-}" || ! -w "''${XDG_RUNTIME_DIR:-}" ]]; then
                      export XDG_RUNTIME_DIR="''${TMPDIR:-/tmp}"
                    fi

                    export CPATH="${pkgs.zlib.dev}/include:${pkgs.lz4.dev}/include:''${CPATH:-}"
                    export LIBRARY_PATH="${pkgs.zlib}/lib:${pkgs.lz4.lib}/lib:''${LIBRARY_PATH:-}"
                    export LD_LIBRARY_PATH="${pkgs.zlib}/lib:${pkgs.lz4.lib}/lib:''${LD_LIBRARY_PATH:-}"
                    sbt 'runMain gadgets.hpc3_2.HPC3_2Sim'
                    sbt 'runMain gadgets.masked_mul.GaloisFieldSim'
                    sbt 'runMain gadgets.hpc4.HPC4Sim'
                    sbt 'runMain gadgets.hpcc.HPCCSim'
                    sbt 'runMain ciphers.present.PRESENTSim'
                    sbt 'runMain ciphers.midori.Midori64Sim'
                    sbt 'runMain ciphers.prince.PRINCESim'
                    sbt 'runMain ciphers.skinny.SKINNY64Sim'
                '';
            };
            packages.verifmsi = pkgs.writeShellApplication {
                name = "verifmsi";
                runtimeInputs = [
                  pkgs.sbt
                  pkgs.yosys
                  self'.packages.verifmsi-wrapper
                ];
                text = ''
                    # sbt creates its boot socket below XDG_RUNTIME_DIR. Batch jobs often
                    # inherit an inaccessible /run/user/<uid> from the submit node.
                    if [[ -z "''${XDG_RUNTIME_DIR:-}" || ! -w "''${XDG_RUNTIME_DIR:-}" ]]; then
                      export XDG_RUNTIME_DIR="''${TMPDIR:-/tmp}"
                    fi

                    RESULTS_DIR="$(pwd)/verifmsi/results"
                    mkdir -p "$RESULTS_DIR"

                    sbt 'runMain gadgets.hpc3_2.HPC3_2Syn gen-only'
                    sbt 'runMain gadgets.hpc4.HPC4Syn gen-only'
                    sbt 'runMain gadgets.hpcc.HPCCSyn gen-only'
                    cd verifmsi
                    while read -r CONFIG SHARES; do
                        [[ -z "$SHARES" || "$SHARES" =~ ^# ]] && continue

                        if [[ "$CONFIG" == "OHPCC" ]]; then
                            BASE_NAME="HPCC_OPini_1bits_''${SHARES}shares_2z_y"
                            IN_FILES="../hw/gen/hpcc/rtl/''${BASE_NAME}.v"
                            TOP_MODULE="HPCC"
                        elif [[ "$CONFIG" == "HPCC" ]]; then
                            BASE_NAME="HPCC_Pini_1bits_''${SHARES}shares_2z_y"
                            IN_FILES="../hw/gen/hpcc/rtl/''${BASE_NAME}.v"
                            TOP_MODULE="HPCC"
                        elif [[ "$CONFIG" == "HPC3_2" ]]; then
                            BASE_NAME="HPC3_2_1bits_''${SHARES}shares"
                            IN_FILES="../hw/gen/hpc3_2/rtl/''${BASE_NAME}.v"
                            TOP_MODULE="HPC3_2"
                        elif [[ "$CONFIG" == "HPC4" ]]; then
                            BASE_NAME="HPC4_1bits_''${SHARES}shares"
                            IN_FILES="../hw/gen/hpc4/rtl/''${BASE_NAME}.v"
                            TOP_MODULE="HPC4"
                        else
                            echo "Error: Unsupported TOP_MODULE '$TOP_MODULE'" >&2
                            exit 1
                        fi

                        IN_FILES="$IN_FILES" \
                        TOP_MODULE="$TOP_MODULE" \
                        OUT_FILE="netlists/''${BASE_NAME}.json" \
                        yosys synth.tcl 2>&1 | tee "$RESULTS_DIR/''${BASE_NAME}.yosys.log"

                        verifmsi-wrapper "config/''${BASE_NAME}.json" 2>&1 | tee "$RESULTS_DIR/''${BASE_NAME}.log"

                    done << 'EOF'
                    HPC3_2 2
                    HPC3_2 3
                    HPC3_2 4
                    HPC4 2
                    HPC4 3
                    HPC4 4
                    HPCC 2
                    HPCC 3
                    HPCC 4
                    OHPCC 2
                    OHPCC 3
                    EOF
                '';
            };
            packages.proof = pkgs.writeShellApplication {
              name = "proof";
              runtimeInputs = [
                pkgs.python3
              ];
              text = ''
                export PYTHONDONTWRITEBYTECODE=1
                python3 ${./proof-script}/run.py
              '';
            };
            packages.prolead = pkgs.writeShellApplication {
              name = "prolead";
              text = ''
                echo "The PROLEAD version used for the paper is not public." >&2
                exit 1
              '';
            };
            formatter = pkgs.nixfmt-tree;
          };
      }
    );
}
