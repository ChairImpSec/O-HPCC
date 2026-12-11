import os
import subprocess
import sys
import time
from collections.abc import Iterator
from typing import Any

import fire

from sbox_sat_search import sbox as sb
from sbox_sat_search.sbox import Gadget, LoopBits, SATModel, Topology


def environment(sat_cmd: str) -> str:
    env = f"{len(os.sched_getaffinity(0))} CPUs available"
    freq = "/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq"
    if os.path.exists(freq):
        env += f" at up to {int(open(freq).read()) / 1e6:.1f} GHz"
    solver = sat_cmd.split()[0]
    version = subprocess.run([solver, "--version"], capture_output=True, text=True).stdout.strip()
    return f"{env}, SAT solver: {solver} {version} (command: {sat_cmd})"


class CLI:
    def __init__(self, sbox: str = "present", sat_cmd: str = "plingeling", d: int = 3) -> None:
        """
        :param sbox: present, midori, skinny, prince, or 2^n hex values, e.g. "C 5 6 B 9 0 A D 3 E F 8 4 7 1 2".
        :param sat_cmd: SAT solver command (DIMACS on stdin, SAT competition format on stdout).
        :param d: Security order at which the cost is evaluated.
        """
        self.name = str(sbox).lower() if str(sbox).lower() in sb.SBOXES else None
        self.sbox = sb.parse_sbox(sbox)
        self.sat_cmd, self.d = sat_cmd, d
        print(f"Runtime Info: {environment(sat_cmd)}")

    def _check(self, t: Topology, loops: LoopBits) -> tuple[sb.Encoding, SATModel | None]:
        enc = sb.Encoding(t, self.sbox, loops)
        print(f"  cost {t.cost(self.d):4}  {str(t):40} ", end="", flush=True)
        status, model, sec = enc.cnf.solve(self.sat_cmd)
        print(f"{status:7} {sec:9.2f} s  ({enc.cnf.nvars} vars, {len(enc.cnf.clauses)} clauses)", flush=True)
        return enc, model

    def search(
        self, out: str | None = None, loops: LoopBits = [], min_cubic: int = 0
    ) -> None:
        """
        Check S-box implementations in cost-ascending order.

        :param out: Write the design to <out>.txt.
        :param loops: Looped bits as (output bit, input bit) pairs, e.g. "[(0, 0), (2, 1)]".
        :param min_cubic: Skip topologies with fewer 3-input gadgets (for PRINCE)
        """
        deg = sb.algebraic_degree(self.sbox)

        def feasible(t: Topology) -> bool:
            num_cubic = sum(g.arity == 3 for g in t)
            if deg >= 2 and len(t) == 0: # we need at least one gadget for non-linear operations
                return False
            if deg >= 3 and num_cubic == 0: # we need at least one cubic gadget for deg >= 3
                return False
            return num_cubic >= min_cubic # additionally skip the ones we don't want to check

        candidates: Iterator[tuple[int, Topology]] = (
            (c, t) for c, t in sb.all_topologies(self.d) if feasible(t)
        )
        if loops:
            candidates = sb.with_notions(candidates, self.d)
        print(f"Search: S-box {self.name or self.sbox}, degree {deg}, looped bits {loops or 'none'}")
        start = time.monotonic()
        functional: dict[Topology, bool] = {}
        for c, t in candidates:
            if loops:
                # create the same topology but with only PINI gadgets
                base = Topology(Gadget(g.arity, g.num_z, g.has_y) for g in t)
                if base not in functional:
                    # is that even satisfiable?
                    functional[base] = self._check(base, [])[1] is not None
                if not functional[base]:
                    # If not, then we don't need to check the O-PINI variants
                    continue
            enc, model = self._check(t, loops)
            if model is not None:
                stats = {"search_seconds": time.monotonic() - start}
                print(f"Found {t} (cost {c}) after {stats['search_seconds']:.1f} s.")
                return self._minimize_xor_terms(enc, model, out, stats)
        print("No solution found.")
        sys.exit(2)

    def optimize(self, topology: list[tuple[Any, ...]], out: str | None = None, loops: LoopBits = []) -> None:
        """
        Optimize a fixed topology to have the least amount of O-PINI gadgets based on feedback bits.

        :param topology: List of gadgets (arity, num_z, has_y=False, opini=False)
        """
        t = Topology(topology)
        variants = sorted(sb.notion_variants(t), key=lambda v: (v.cost(self.d), str(v))) \
            if loops else [t]
        start = time.monotonic()
        for v in variants:
            enc, model = self._check(v, loops)
            if model is not None:
                return self._minimize_xor_terms(enc, model, out, {"search_seconds": time.monotonic() - start})
        print("Not satisfiable.")
        sys.exit(2)

    def _minimize_xor_terms(self, enc: sb.Encoding, model: SATModel, out: str | None, stats: dict[str, float]) -> None:
        """Minimize ~the number of XOR terms (by minimizing the number of active parameters)"""
        start = time.monotonic()
        while True:
            k = sum(v in model for v in enc.params)
            print(f"  {k} XOR terms", flush=True)
            enc.cnf.atmost(enc.params, k - 1)
            _, new, _ = enc.cnf.solve(self.sat_cmd)
            if new is None:
                # we are done, no smaller model exists
                break
            model = new

        stats |= {"optimize_seconds": time.monotonic() - start}
        design = enc.describe(model, self.name)
        design += f"\nsearch {stats['search_seconds']:.1f} s, optimization {stats['optimize_seconds']:.1f} s\n"
        print("\n" + design)
        if out:
            with open(f"{out}.txt", "w") as f:
                f.write(design)
            print(f"Written {out}.txt")


if __name__ == "__main__":
    fire.Fire(CLI)
