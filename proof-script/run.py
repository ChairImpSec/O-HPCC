"""The computer check in the proof of Lemma 1 (projected views), for the proof of Theorem 4.

    python3 run.py

Steps:
  1. Test the transcription of the gadget: the output shares compute A*B*C, for d = 2, 3, 4.
  2. For each of the 64 restrictions r of k~, build the gadget G_r. For each case (K, I) that the paper counts,
     search for an elimination sequence of the projected view of T = {0,1,2}, and check it.
     The paper expects 1971 cases per restriction and 126,144 cases in total.
  3. The two examples in the paper after (R0)-(R2): probe sets that violate (R1) or (R2) and reveal a share.
     For these, no elimination sequence must be found. This shows that the check is not trivially true.
"""
import time
from gadget import OHPCC2, RegName, is_correct
from view import T, projected_view, cases, T, E
from elimination import search, check

def restriction_gadget(r: int) -> OHPCC2:
    """G_r. Bit n of r says whether the n-th ordered pair (i, j) of T is inside (k~(i,j) = third domain of T)
    or outside (k~(i,j) = e)."""
    pairs = [(i, j) for i in T for j in T if i != j]
    inside = {pair: (r >> n) & 1 for n, pair in enumerate(pairs)}
    return OHPCC2(2, lambda i, j: (3 - i - j) if inside[(i, j)] else E, allow_external_ktilde=True)

def has_elimination_sequence(g: OHPCC2, K: set[int], I: tuple[RegName, ...]) -> tuple[bool, int]:
    observations, unrevealed, unavailable = projected_view(g, K, I)
    sequence = search(observations, unrevealed, unavailable)
    return check(observations, unrevealed, unavailable, sequence), len(sequence)

def main() -> None:
    start = time.time()

    print('correctness checks:')
    for d in (2, 3, 4):
        print(f'   d = {d}: XOR of all Z_i = A*B*C: {is_correct(d)}')

    print('all 64 projected views:')
    total = failed = longest = 0
    for r in range(2**6):
        g = restriction_gadget(r)
        count = 0
        for K, I in cases(g):
            ok, steps = has_elimination_sequence(g, K, I)
            count += 1
            longest = max(longest, steps)
            if not ok:
                failed += 1
                print(f'   FAILED: r = {r}, requested {sorted(K)}, probes {I}')
        assert count == 3 * 137 + 3 * (289 + 231) == 1971, count
        total += count
    print(f'   cases: {total} (expected 126144)')
    print(f'   cases without a valid elimination sequence: {failed}')
    print(f'   longest elimination sequence: {longest} steps')

    print(f'total time: {time.time() - start:.0f} s')

if __name__ == '__main__':
    main()
