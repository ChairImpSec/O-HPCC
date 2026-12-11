from itertools import combinations
from typing import Iterable, Iterator
from gadget import FIRST_LEVEL, OHPCC2, Poly, RegName, Var, mask, add, variables, is_share

T = (0, 1, 2)
E = 3

View = tuple[dict[RegName, Poly], set[Var], set[Var]]   # (observations, unrevealed masks, unavailable shares)
Case = tuple[set[int], tuple[RegName, ...]]             # (requested domains K, probes I)

def probes(g: OHPCC2, K: set[int]) -> list[RegName]:
    """All probes within T whose input domain is requested."""
    return sorted(n for n in g.reg if g.indices[n] <= set(T) and g.input_domain[n] in K)

def masks_with_indices_T(g: OHPCC2) -> set[Var]:
    """All first- and second-level masks whose indices are exactly T."""
    return {v for p in g.reg.values() for v in variables(p)
            if isinstance(v[1], tuple) and not v[0].startswith('th') and set(v[1]) == set(T)}

def blinded_domains(g: OHPCC2) -> dict[Var, set[int]]:
    """For each first-level mask with indices T: the domains of the shares it blinds in R_beta / R_varsigma
    (Table tab:level1-masks)."""
    out: dict[Var, set[int]] = {}
    for name, p in g.reg.items():
        if name[0] in ('R_beta', 'R_varsigma') and g.indices[name] == set(T):
            domain = [v[1] for v in variables(p) if is_share(v)][0]
            assert isinstance(domain, int)
            for v in variables(p):
                if not is_share(v):
                    out.setdefault(v, set()).add(domain)
    return out

def projected_view(g: OHPCC2, K: set[int], I: Iterable[RegName]) -> View:
    observations: dict[RegName, Poly] = {}
    for name, p in g.reg.items():
        if name[0] in ('R_beta', 'R_varsigma', 'R_tau', 'R_epsilon') and name[1] in K and g.indices[name] == set(T):
            observations[name] = p
    if len(K) == 2:
        l = [x for x in T if x not in K][0]
        for i in K:
            for j in K:
                if i != j:
                    observations[('Sigma~', i, j, l)] = add(
                        mask('taa', i, j, l), mask('tab', i, l, j), mask('ea', i, j, l), mask('eb', i, l, j))
                    observations[("Sigma~'", i, j, l)] = add(mask('tac', i, j, l), mask('ec', i, j, l))
    observed: set[Var] = set()
    for name in I:
        observed |= variables(g.reg[name])
    blinds = blinded_domains(g)
    revealed = {m for m in masks_with_indices_T(g)
                if m in observed or (m[0] in FIRST_LEVEL and blinds[m] <= set(K))}
    unrevealed = masks_with_indices_T(g) - revealed
    unavailable: set[Var] = {(X, x) for X in 'ABC' for x in T if x not in K}
    return observations, unrevealed, unavailable

def cases(g: OHPCC2) -> Iterator[Case]:
    """
    One requested domain i:        every set of at most two of the 16 probes with input domain i.
    Two requested domains i, j:    first case of (R2): at most one probe with input domain i and at most one with input domain j.
                                   second case of (R2): sets of probes on R_theta*(i,j), R_theta*(j,i) 
                                   with at least two probes of the same input domain.
    """
    for i in T:
        P = probes(g, {i})
        for size in range(3):
            for I in combinations(P, size):
                yield {i}, I
    for i, j in combinations(T, 2):
        K = {i, j}
        Pi: list[RegName | None] = [None, *probes(g, {i})]
        Pj: list[RegName | None] = [None, *probes(g, {j})]
        for a in Pi:
            for b in Pj:
                yield K, tuple(p for p in (a, b) if p)
        theta = [p for p in probes(g, K) if g.indices[p] == K]
        for size in range(len(theta) + 1):
            for I in combinations(theta, size):
                if any(sum(1 for p in I if g.input_domain[p] == h) >= 2 for h in K):
                    yield K, I
