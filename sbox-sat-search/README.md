# sbox-sat-search

A helper tool to find small S-box implementations using 2- and 3-input (O-)PINI gadgets, considering looped bits.

```bash
nix run .#search
# some examples for specific searches:
nix run . -- --sbox skinny search --out skinny
nix run . -- --sbox prince search --min_cubic 2 --out prince
# find the minimum number of O-PINI gadgets for a given topology, considering y2 loops back to x2 
nix run . -- --sbox present optimize "[(3, 2), (2, 2), (2, 2)]" --loops "[(2, 2)]" --out present_loop2
```
