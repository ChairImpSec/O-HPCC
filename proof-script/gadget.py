"""The registers of O-HPCC^{2+} as polynomials."""

from typing import Callable

Var = tuple[str, int] | tuple[str, tuple[int, ...]]  # ('B', 1) or ('ba', (0, 1, 2))
Monomial = tuple[Var, ...]  # sorted multiset of variables
Poly = frozenset[Monomial]  # a sum of monomials
RegName = tuple[str | int, ...]  # a register, e.g. ('R_beta', 0, 1, 2)
KTilde = Callable[[int, int], int]  # k~(i, j)


def var(v: Var) -> Poly:
    return frozenset({(v,)})


def add(*polys: Poly) -> Poly:
    out: set[Monomial] = set()
    for p in polys:
        out ^= set(p)
    return frozenset(out)


def mul(p: Poly, q: Poly) -> Poly:
    out: set[Monomial] = set()
    for a in p:
        for b in q:
            out ^= {tuple(sorted(a + b))}
    return frozenset(out)


ZERO: Poly = frozenset()
ONE: Poly = frozenset({()})


def variables(p: Poly) -> set[Var]:
    return {v for mono in p for v in mono}


def is_share(v: Var) -> bool:
    return v[0] in ("A", "B", "C")


def A(i: int) -> Poly:
    return var(("A", i))


def B(i: int) -> Poly:
    return var(("B", i))


def C(i: int) -> Poly:
    return var(("C", i))


SYMMETRY: dict[str, tuple[int, int] | None] = {
    "ba": (0, 1),
    "bb": (0, 2),
    "bc": (0, 1),
    "bd": (0, 2),
    "ca": (0, 2),
    "cb": (0, 1),
    "cc": (0, 2),
    "cd": (0, 1),
    "taa": (0, 1),
    "tab": (0, 2),
    "tac": None,
    "ea": (0, 2),
    "eb": (0, 1),
    "ec": None,
    "th0": (0, 1),
    "th1": (0, 1),
    "th2": (0, 1),
    "th3": (0, 1),
}
FIRST_LEVEL = ("ba", "bb", "bc", "bd", "ca", "cb", "cc", "cd")


def mask(name: str, *indices: int) -> Poly:
    idx = list(indices)
    swap = SYMMETRY[name]
    if swap and idx[swap[0]] > idx[swap[1]]:
        idx[swap[0]], idx[swap[1]] = idx[swap[1]], idx[swap[0]]
    return var((name, tuple(idx)))


def modular_ktilde(n: int) -> KTilde:
    """j+2 if j+1 = i, else j+1, both mod n = d+1."""
    return lambda i, j: (j + 2) % n if (j + 1) % n == i else (j + 1) % n


class OHPCC2:
    def __init__(
        self, d: int, ktilde: KTilde | None = None, allow_external_ktilde: bool = False
    ) -> None:
        self.d, self.n = d, d + 1
        self.kt = ktilde or modular_ktilde(self.n)
        self.external = allow_external_ktilde
        self.reg: dict[RegName, Poly] = {}
        self.input_domain: dict[RegName, int] = {}
        self.indices: dict[RegName, frozenset[int]] = {}
        D = range(self.n)
        for i in D:
            for j in D:
                if j == i:
                    continue
                assert self.kt(i, j) not in (i, j)
                assert 0 <= self.kt(i, j) < self.n or (
                    allow_external_ktilde and self.kt(i, j) == self.n
                )
                for k in D:
                    if k in (i, j):
                        continue
                    m = mask
                    self._put(
                        ("R_beta", i, j, k),
                        j,
                        {i, j, k},
                        add(
                            B(j),
                            m("ba", i, j, k),
                            m("bb", i, j, k),
                            m("bc", i, j, k),
                            m("bd", i, j, k),
                        ),
                    )
                    self._put(
                        ("R_varsigma", i, j, k),
                        k,
                        {i, j, k},
                        add(
                            C(k),
                            m("ca", i, j, k),
                            m("cb", i, j, k),
                            m("cc", i, j, k),
                            m("cd", i, j, k),
                        ),
                    )
                    self._put(
                        ("R_tau", i, j, k),
                        j,
                        {i, j, k},
                        add(
                            mul(
                                add(B(j), m("bc", i, j, k), m("bd", i, j, k)),
                                add(m("cc", i, j, k), m("cd", i, j, k)),
                            ),
                            mul(
                                add(C(j), m("ca", i, k, j), m("cb", i, k, j)),
                                add(m("bc", i, k, j), m("bd", i, k, j)),
                            ),
                            (
                                mul(B(j), C(j)) if k == self.kt(i, j) else ZERO
                            ),  # delta(k, k~) B_j C_j
                            m("taa", i, j, k),
                            m("tab", i, j, k),
                            m("tac", i, j, k),
                        ),
                    )
                    self._put(
                        ("R_epsilon", i, j, k),
                        j,
                        {i, j, k},
                        add(
                            mul(
                                add(B(j), m("ba", i, j, k), m("bb", i, j, k)),
                                add(m("ca", i, j, k), m("cb", i, j, k)),
                            ),
                            mul(
                                add(C(j), m("cc", i, k, j), m("cd", i, k, j)),
                                add(m("ba", i, k, j), m("bb", i, k, j)),
                            ),
                            m("ea", i, j, k),
                            m("eb", i, j, k),
                            m("ec", i, j, k),
                        ),
                    )
                kt = self.kt(i, j)
                others = [k for k in D if k not in (i, j)]
                # the inner parts of R_theta .. R_theta''' (everything that is multiplied with A_i)
                inner = [
                    add(
                        mul(B(i), m("ca", i, kt, j)),
                        mul(C(i), m("ba", i, j, kt)),
                        *[
                            add(
                                m("taa", i, j, k),
                                m("tab", i, k, j),
                                m("ea", i, j, k),
                                m("eb", i, k, j),
                            )
                            for k in others
                        ]
                    ),
                    add(
                        mul(B(i), m("cc", i, kt, j)),
                        mul(C(i), m("bc", i, j, kt)),
                        *[add(m("tac", i, j, k), m("ec", i, j, k)) for k in others]
                    ),
                    add(mul(B(i), m("cb", i, kt, j)), mul(C(i), m("bb", i, j, kt))),
                    add(mul(B(i), m("cd", i, kt, j)), mul(C(i), m("bd", i, j, kt))),
                ]
                for t, s in enumerate(inner):
                    self._put(
                        ("R_theta" + "'" * t, i, j),
                        i,
                        {i, j},
                        add(mul(A(i), s), mask(f"th{t}", i, j)),
                    )

    def _put(
        self, name: RegName, input_domain: int, indices: set[int], poly: Poly
    ) -> None:
        self.reg[name] = poly
        self.input_domain[name] = input_domain
        self.indices[name] = frozenset(indices)

    def Z(self, i: int) -> Poly:
        assert not self.external
        D, kt, r = range(self.n), self.kt, self.reg
        terms = [mul(mul(A(i), B(i)), C(i))]
        for j in D:
            if j == i:
                continue
            terms.append(mul(mul(A(i), B(i)), r[("R_varsigma", i, kt(i, j), j)]))
            terms.append(mul(mul(A(i), C(i)), r[("R_beta", i, j, kt(i, j))]))
            for k in D:
                if k in (i, j):
                    continue
                terms.append(
                    mul(A(i), mul(r[("R_beta", i, j, k)], r[("R_varsigma", i, j, k)]))
                )
                terms.append(mul(A(i), r[("R_tau", i, j, k)]))
                terms.append(mul(A(i), r[("R_epsilon", i, j, k)]))
            terms += [r[("R_theta" + "'" * t, i, j)] for t in range(4)]
        return add(*terms)


def is_correct(d: int) -> bool:
    g = OHPCC2(d)

    def total(X: str) -> Poly:
        return add(*[var((X, i)) for i in range(g.n)])

    return add(*[g.Z(i) for i in range(g.n)]) == mul(
        mul(total("A"), total("B")), total("C")
    )
