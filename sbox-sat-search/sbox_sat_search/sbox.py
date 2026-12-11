"""
Single-cycle S-box implementations made up of an affine layer, a non-linear layer (HPC3/4 + HPCC/O-HPCC)
and another affine layer.

HPC3(z) / HPC4(z)       2-input PINI / O-PINI gadget, with z shared outputs 
HPCC(z) / O-HPCC(z)     3-input PINI / O-PINI gadget, with z shared outputs
HPCC(z,y) / O-HPCC(z, y) ... with the additional output y = b * c
"""

import heapq
from collections import Counter
from collections.abc import Iterable, Iterator
from itertools import product
from typing import Any, NamedTuple

from sbox_sat_search.cnf import CNF

SBOXES = {
    "present": "C 5 6 B 9 0 A D 3 E F 8 4 7 1 2",
    "midori": "C A D 3 E B F 7 8 9 1 5 0 2 4 6",
    "skinny": "C 6 9 0 1 A 2 B 3 8 5 D 4 E 7 F",
    "prince": "B F 3 2 A C 9 1 6 7 8 0 E 5 D 4",
}

NAMES = {(2, False): "HPC3", (2, True): "HPC4", (3, False): "HPCC", (3, True): "O-HPCC"}


class Gadget(NamedTuple):
    arity: int
    num_z: int = 1
    has_y: bool = False
    opini: bool = False

    def __str__(self) -> str:
        return f"{NAMES[self.arity, self.opini]}({self.num_z}{',y' if self.has_y else ''})"

    def random_bits(self, d: int = 3) -> int:
        n = d + 1
        quad, cube, y = n * (n - 1) // 2, n * (n - 1) * (n - 2) // 2, int(self.has_y)
        if self.arity == 2:
            return (2 * self.num_z + 3) * quad if self.opini else (self.num_z + 1) * quad
        if self.opini:
            return 9 + 2 * self.num_z + 2 * y if n == 2 else 16 * cube + 4 * self.num_z * quad + 4 * y * (n - 1)
        return 3 + self.num_z + y if n == 2 else 6 * cube + (self.num_z + 1) * quad + y * (n - 1)


class Topology(tuple[Gadget, ...]):
    """
    A multiset of gadgets, specfiying which gadgets make up the non-linear layer of the S-box.
    The gadgets are kept in sorted order, since the ordering of them doesn't matter.
    """

    def __new__(cls, gadgets: Iterable[Iterable[Any]] = ()) -> "Topology":
        return super().__new__(cls, sorted((Gadget(*g) for g in gadgets), reverse=True))

    def __str__(self) -> str:
        return " + ".join(map(str, self)) or "(none)"

    def cost(self, d: int = 3) -> int:
        """Random bits per cycle at order d."""
        return sum(g.random_bits(d) for g in self)


LoopBits = list[tuple[int, int]]  # (j, k): output bit j is fed back to input bit k of the same S-box
Params = list[int]
SATModel = set[int]


def all_topologies(d: int = 3) -> Iterator[tuple[int, Topology]]:
    """
    Yield all PINI topologies as (cost, topology) in ascending order of cost. Every topology is reached from the
    empty one by adding a gadget, a Z output, or a Y output, which all increase the cost, so a Dijkstra-style
    traversal visits them in cost order.
    """
    heap: list[tuple[int, str, Topology]] = [(0, "", Topology())]
    seen: set[Topology] = {Topology()}
    while heap:
        c, _, t = heapq.heappop(heap)
        yield c, t
        # compute the next larger topology "in all directions"
        # we can either add a new gadget..
        succ = [t + (Gadget(2),), t + (Gadget(3),), t + (Gadget(3, 1, True),)]
        for i, g in enumerate(t):
            # ... add an extra z output to a gadget ...
            succ.append(t[:i] + (Gadget(g.arity, g.num_z + 1, g.has_y),) + t[i + 1 :])
            if g.arity == 3 and not g.has_y:
                # ... or add an extra y output to a 3-input gadget.
                succ.append(t[:i] + (Gadget(g.arity, g.num_z, True),) + t[i + 1 :])
        for s in map(Topology, succ):
            if s not in seen:
                seen.add(s)
                heapq.heappush(heap, (s.cost(d), str(s), s))


def notion_variants(t: Topology) -> list[Topology]:
    """
    All assignments of PINI / O-PINI to the gadgets of t. Identical gadgets are interchangeable, so for a gadget
    that occurs n times, only the number k = 0..n of O-PINI copies matters.
    """
    counts = Counter(Gadget(g.arity, g.num_z, g.has_y) for g in t)  # how often each gadget type appears
    variants = []
    # if we have (1, 2, 1) counters of gadgets, we can make (0, 0, 0) up to (1, 2, 1) of those O-PINI.
    # We take the product of all the "up to" ranges for each kind of gadget in the topology.
    for num_opini in product(*(range(n + 1) for n in counts.values())):
        gadgets = []
        for (g, n), k in zip(counts.items(), num_opini):
            gadgets += [Gadget(g.arity, g.num_z, g.has_y, opini=True)] * k # k of them are O-PINI
            gadgets += [g] * (n - k) # the rest is PINI
        variants.append(Topology(gadgets))
    return variants


def with_notions(topologies: Iterable[tuple[int, Topology]], d: int = 3) -> Iterator[tuple[int, Topology]]:
    """Add O-PINI variants to a topology iterator in cost-order"""
    heap: list[tuple[int, str, Topology]] = []
    it = iter(topologies)
    nxt = next(it, None)
    while heap or nxt:
        while nxt and (not heap or nxt[0] <= heap[0][0]):
            for v in notion_variants(nxt[1]):
                heapq.heappush(heap, (v.cost(d), str(v), v))
            nxt = next(it, None)
        c, _, v = heapq.heappop(heap)
        yield c, v


def parse_sbox(s: str | list[int]) -> list[int]:
    s = SBOXES.get(str(s).lower(), s)
    values = [int(v, 16) for v in s.replace(",", " ").split()] if isinstance(s, str) else list(s)
    if len(values) < 2 or len(values) & (len(values) - 1) or max(values) >= len(values):
        raise ValueError("malformed S-box: expected 2^n values in [0, 2^n)")
    return values


def algebraic_degree(sbox: list[int]) -> int:
    n, deg = (len(sbox) - 1).bit_length(), 0
    for bit in range(n):
        anf = [(v >> bit) & 1 for v in sbox]
        for i in range(n):  # Moebius transform
            for x in range(len(anf)):
                if x >> i & 1:
                    anf[x] ^= anf[x ^ (1 << i)]
        deg = max([deg] + [x.bit_count() for x, v in enumerate(anf) if v])
    return deg


class Encoding:
    """
    An encoding of a S-box topology for an S-box with some output bits looped back to itself.
    """

    def __init__(self, t: Topology, sbox: list[int], loops: LoopBits):
        self.t, self.sbox, self.loops = t, sbox, loops
        self.n = n = (len(sbox) - 1).bit_length()
        cnf = self.cnf = CNF()

        # The parameters ("weights") that the SAT solver must tune to make the
        # circuit correct.
        self.params: list[int] = []

        def new_params(count: int) -> list[int]:
            p = [cnf.var() for _ in range(count)]
            self.params += p
            return p

        # An affine transformation on the inputs takes n factors and 1 bias
        def affine() -> Params:
            return new_params(n + 1)

        # Operands of all the gadgets in the topology are affine inputs
        self.ops: list[dict[str, Any]] = []
        for g in t:
            a = [affine() for _ in range(g.num_z)]
            b = affine()
            c = affine() if g.arity == 3 else None
            self.ops.append({"a": a, "b": b, "c": c})

        # Outputs of all gadgets
        self.ports: list[tuple[int, str]] = []
        for i, g in enumerate(t):
            self.ports += [(i, f"z{j}") for j in range(g.num_z)]
            if g.has_y:
                self.ports.append((i, "y"))

        # y_j is an affine function of x and the gadget outputs.
        # Note: We ignore registers here, i.e. x must be pipelined 'manually'
        self.out: list[Params] = [affine() for _ in range(n)]
        self.sel: list[list[int]] = [new_params(len(self.ports)) for _ in range(n)]

        for x in range(len(sbox)):
            # evaluate an affine function based on parameters and the concrete input x
            def value(p: Params) -> int:
                return cnf.xor([p[0]] + [p[1 + i] for i in range(n) if x >> i & 1])

            port_values: dict[tuple[int, str], int] = {}
            for i, (g, o) in enumerate(zip(t, self.ops)):
                shared = value(o["b"]) if o["c"] is None else cnf.and_(value(o["b"]), value(o["c"]))
                for j, a in enumerate(o["a"]):
                    port_values[i, f"z{j}"] = cnf.and_(value(a), shared)
                port_values[i, "y"] = shared
            for j in range(n):
                terms = [cnf.and_(s, port_values[p]) for s, p in zip(self.sel[j], self.ports)]
                y = cnf.xor([value(self.out[j])] + terms)
                cnf.add([y] if sbox[x] >> j & 1 else [-y])

        # Ensure that the output of a PINI gadget is not looped back to itself.
        for i, g in enumerate(t):
            if g.opini:
                # we only care about PINI gadgets
                continue
            operands = [p for p in self.ops[i]["a"] + [self.ops[i]["b"], self.ops[i]["c"]] if p]
            for j, k in loops:
                # s: does y_j use this output port of gadget i?
                for s, (pi, _) in zip(self.sel[j], self.ports):
                    if pi == i:
                        for p in operands:
                            # either we don't contribute to the output bit (-s)
                            # or we don't take the input bit in this operand (-p[1 + k])
                            cnf.add([-s, -p[1 + k]])

    def describe(self, model: SATModel, name: str | None = None) -> str:
        def expr(p: Params, terms: tuple[str, ...] | list[str] = ()) -> str:
            xs = [f"x{i}" for i in range(self.n) if p[1 + i] in model]
            return " ^ ".join(xs + list(terms) + (["1"] if p[0] in model else [])) or "0"

        sbox = " ".join(f"{v:X}" for v in self.sbox)
        lines = [
            f"S-box        {name + '  ' if name else ''}{sbox}",
            f"looped bits  {', '.join(f'y{j}->x{k}' for j, k in self.loops) or 'none'}",
            f"topology     {self.t}",
            f"random bits  " + ", ".join(f"d={d}: {self.t.cost(d)}" for d in (1, 2, 3)),
            f"XOR terms    {sum(v in model for v in self.params)}",
            "",
        ]
        for i, (g, o) in enumerate(zip(self.t, self.ops)):
            operands = [("b", o["b"])] + ([("c", o["c"])] if o["c"] is not None else [])
            operands += [(f"a{j}", a) for j, a in enumerate(o["a"])]
            for k, (op, p) in enumerate(operands):
                head = f"g{i}  {str(g):12}" if k == 0 else ""
                lines.append(f"{head:18}{op:3}= {expr(p)}")
        lines.append("")
        for j in range(self.n):
            used = [f"g{i}.{port}" for s, (i, port) in zip(self.sel[j], self.ports) if s in model]
            lines.append(f"y{j} = {expr(self.out[j], used)}")
        return "\n".join(lines) + "\n"
