{
  description = "SAT-based search for single-cycle masked S-box implementations";

  inputs = {
    nixpkgs.url = "github:nixos/nixpkgs?ref=nixos-unstable";
    flake-parts.url = "github:hercules-ci/flake-parts";
  };

  outputs =
    inputs@{ flake-parts, ... }:
    flake-parts.lib.mkFlake { inherit inputs; } {
      systems = [ "x86_64-linux" ];
      perSystem =
        { self', pkgs, ... }:
        let
          python = pkgs.python3.withPackages (ps: [
            ps.fire
            ps.python-sat
          ]);
          # we use plingeling
          sbox-sat-search = pkgs.writeShellApplication {
            name = "sbox-sat-search";
            runtimeInputs = [
              python
              pkgs.lingeling
            ];
            text = ''PYTHONPATH=${./.} exec python -m sbox_sat_search "$@"'';
          };
        in
        {
          packages.default = sbox-sat-search;

          packages.search = pkgs.writeShellApplication {
            name = "search";
            runtimeInputs = [ sbox-sat-search ];
            text = ''
              mkdir -p results
              # plingeling would otherwise use all cores of the machine, ignoring e.g. Slurm's CPU allocation.
              sat_cmd="plingeling -t ''${SLURM_CPUS_PER_TASK:-8}"
              # Allow filtering of runs to only run specific searches
              only=" $* "
              run() {
                name=$1; shift
                if [[ "$only" != "  " && "$only" != *" $name "* ]]; then return 0; fi
                sbox-sat-search --sat_cmd "$sat_cmd" "$@" --out "results/$name" | tee "results/$name.log"
              }

              for s in present midori skinny; do
                run "$s" --sbox "$s" search
              done
              run prince --sbox prince search --min_cubic 2

              for bit in 0 1 2 3; do
                run "present_loop$bit" --sbox present \
                  optimize "[(3, 2), (2, 2), (2, 2)]" --loops "[($bit, $bit)]"
              done
              run skinny_loop --sbox skinny \
                optimize "[(3, 2, True), (2, 2), (2, 1)]" --loops "[(0, 0), (1, 1), (2, 2), (3, 3)]"
              run midori_loop --sbox midori \
                optimize "[(3, 2), (2, 2), (2, 2)]" --loops "[(0, 0), (1, 1), (2, 2), (3, 3)]"
              # PRINCE S-boxes 3/15 and 7/11: union of the loops in the forward and backward rounds.
              run prince_loop_3_15 --sbox prince optimize "[(3, 2, True), (3, 2, True), (2, 1)]" \
                --loops "[(0,0), (0,1), (1,0), (1,1), (2,0), (2,1), (2,2), (3,1), (3,3)]"
              run prince_loop_7_11 --sbox prince optimize "[(3, 2, True), (3, 2, True), (2, 1)]" \
                --loops "[(0,0), (0,1), (1,0), (1,1), (2,0), (2,1), (2,2), (3,3)]"
            '';
          };

          devShells.default = pkgs.mkShell {
            packages = [
              python
              pkgs.lingeling
            ];
          };
        };
    };
}
