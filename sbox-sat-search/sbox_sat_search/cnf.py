"""Minimal CNF builder and SAT solver interface."""

import subprocess
import time

from pysat.card import CardEnc, EncType


class CNF:
    def __init__(self) -> None:
        self.nvars = 0
        self.clauses: list[list[int]] = []
        self.false = self.var()
        self.add([-self.false])

    def var(self) -> int:
        self.nvars += 1
        return self.nvars

    def add(self, clause: list[int]) -> None:
        self.clauses.append(list(clause))

    def and_(self, a: int, b: int) -> int:
        out = self.var()
        self.add([a, -out])
        self.add([b, -out])
        self.add([-a, -b, out])
        return out

    def xor(self, lits: list[int]) -> int:
        if not lits:
            return self.false
        acc = lits[0]
        for b in lits[1:]:
            out = self.var()
            self.add([-acc, -b, -out])
            self.add([acc, b, -out])
            self.add([acc, -b, out])
            self.add([-acc, b, out])
            acc = out
        return acc

    def atmost(self, lits: list[int], k: int) -> None:
        card = CardEnc.atmost(lits=lits, bound=k, top_id=self.nvars, encoding=EncType.seqcounter)
        self.nvars = max(self.nvars, card.nv)
        self.clauses.extend(card.clauses)

    def dimacs(self) -> str:
        lines = [f"p cnf {self.nvars} {len(self.clauses)}"]
        lines += [" ".join(map(str, c)) + " 0" for c in self.clauses]
        return "\n".join(lines) + "\n"

    def solve(self, cmd: str) -> tuple[str, set[int] | None, float]:
        """
        Run an external SAT solver (DIMACS on stdin, SAT competition output format on stdout).
        Returns (status, model, seconds) with status "SAT" or "UNSAT".
        """
        start = time.monotonic()
        p = subprocess.run(cmd, shell=True, input=self.dimacs(), capture_output=True, text=True)
        out, err = p.stdout, p.stderr
        seconds = time.monotonic() - start

        status: str | None = None
        model: set[int] = set()
        for line in out.splitlines():
            if line.startswith("s "):
                status = line[2:].strip()
            elif line.startswith("v "):
                model.update(int(v) for v in line[2:].split() if v != "0")
        if status == "SATISFIABLE":
            return "SAT", model, seconds
        if status == "UNSATISFIABLE":
            return "UNSAT", None, seconds
        raise RuntimeError(f"SAT solver {cmd!r} failed (exit code {p.returncode}):\n{err[-2000:]}")
