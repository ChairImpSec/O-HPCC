from dataclasses import dataclass
from gadget import Poly, RegName, Var

@dataclass
class Elim:
    mask: Var
    observation: RegName

@dataclass
class Subst:
    mask: Var
    observation1: RegName
    observation2: RegName
    subst: Poly

Step = Elim | Subst

def contains(poly: Poly, v: Var) -> bool:
    return any(v in mono for mono in poly)

def is_plain_summand(poly: Poly, v: Var) -> bool:
    """v occurs in poly exactly once, as the summand v itself (poly = v + g, g without v)."""
    return [mono for mono in poly if v in mono] == [(v,)]

def search(observations: dict[RegName, Poly], unrevealed: set[Var], unavailable: set[Var]) -> list[Step]:
    """greedy search for an eliminiation sequence"""
    left = dict(observations)
    sequence: list[Step] = []
    progress = True
    while progress:
        progress = False
        for mask in sorted(unrevealed):
            # is this mask the outer blinding mask somewhere? 
            where = [o for o in left if contains(left[o], mask)]
            if len(where) == 1 and is_plain_summand(left[where[0]], mask):
                # use it as a blinding mask in elminiation step
                sequence.append(Elim(mask, where[0]))
                del left[where[0]]
                progress = True
                break
            # otherwise try to use it in a substituion step
            if len(where) == 2 and all(is_plain_summand(left[o], mask) for o in where):
                o1, o2 = where
                # remove the common terms of o1 and o2 that contain an unavailable share
                s = frozenset(mono for mono in left[o1] & left[o2] if any(v in unavailable for v in mono))
                if s:
                    sequence.append(Subst(mask, o1, o2, s))
                    left[o1] = left[o1] ^ s
                    left[o2] = left[o2] ^ s
                    progress = True
                    break
    return sequence

def check(observations: dict[RegName, Poly], unrevealed: set[Var], unavailable: set[Var],
          sequence: list[Step]) -> bool:
    """Return True iff every step is valid and in the end no observation contains an unavailable share."""
    left = dict(observations)
    for step in sequence:
        if step.mask not in unrevealed:
            return False
        holders = {o for o, p in left.items() if contains(p, step.mask)}
        if isinstance(step, Elim):
            # an elimination step can only be applied if the mask is only present in that
            # observation, and that observation has the form o = m + g
            if holders != {step.observation} or not is_plain_summand(left[step.observation], step.mask):
                return False
            del left[step.observation]
        else:
            # a substitution step m <- m + s can be applied when it appers as a plain summand
            # in two observations o1 and o2 and nowehre else.
            o1, o2 = step.observation1, step.observation2
            if o1 == o2 or holders != {o1, o2} or contains(step.subst, step.mask):
                return False
            if not (is_plain_summand(left[o1], step.mask) and is_plain_summand(left[o2], step.mask)):
                return False
            left[o1] = left[o1] ^ step.subst
            left[o2] = left[o2] ^ step.subst
    return not any(v in unavailable for p in left.values() for mono in p for v in mono)
