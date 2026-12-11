# VerifMSI++ wrapper

A small convenience wrapper that runs [VerifMSI++](https://github.com/quentin-meunier/verif_msi_pp) on Yosys JSON netlists.

## Netlists

The wrapper takes a flattened Yosys JSON netlist, which can be generated using [`synth.tcl`](./synth.tcl):

```sh
IN_FILES="a.v b.v" TOP_MODULE=top OUT_FILE=top.json yosys synth.tcl
```

We only support a small subset of cells (`$_AND_`, `$_OR_`, `$_XOR_`, `$_NOT_` and `$_DFF_P_`) and only pipelined designs.

## Configuration

```json
{
  "netlist": "example.json",
  "top_module": "HPCC",
  "inputs": {
    "clk": "public",
    "reset": "public",
    "io_random": "random",
    "io_a_0_0": "0_0",
    "io_a_0_1": "0_1",
    "io_b_0": "1_0",
    "io_b_1": "1_1",
    "io_c_0": "2_0",
    "io_c_1": "2_1"
  },
  "outputs": {
    "io_z_0_0": "3_0",
    "io_z_0_1": "3_1"
  },
  "security": [
    { "property": "opini", "order": 1, "glitches": true }
  ]
}
```

#### Port Annotations

* `"public"` for public inputs, such as an `enc_dec` toggle for a cipher
* `"random"` for random masks, refreshed every cycle 

Secret ports are annotated using variables and share indices. Every bit must be treated as its own variable.

You can define them using the following formats:
* `<var_idx>_<share_idx>`: A specific share of a specific variable (e.g., `"0_1"` is share 1 of variable 0).
* `[var_idx_hi:var_idx_lo]_<share_idx>`: A range of variables assigned to a single share index (e.g., `"[7:0]_0"` means share 0 of variables 7 down to 0).
* `<var_idx>_[share_idx_hi:share_idx_lo]`: A single variable split across a range of shares (e.g., `"0_[7:0]"` means variable 0 shared into 8 shares).

#### Security Notions

`security` is a required array. Each entry has a `property`, an `order` (default 1), `glitches` (default `false`) and `allow_false_positives` (default `false`). All entries are verified in order, and the exit code is 1 if any of them fails. An empty array (`[]`) skips verification and only parses the config and netlist.

When `allow_false_positives` is set to `true`, VerifMSI++'s `noFalsePositive` mode is disabled for that notion, which reduces verification effort at the cost of potentially reporting leakages that do not hold in practice.

The tool supports the security notions `ni, sni, pini, opini, rni` from VerifMSI++, though we only use (and tested) PINI and O-PINI. TPS is not supported, because VerifMSI++ requires explicit secret variables and masks for it instead of shares.

## License

- VerifMSI++ is published under [GPL-3.0-only](./LICENSE), so this wrapper is also published under `GPL-3.0-only`
- `include/json.hpp` is MIT licensed, published at <https://github.com/nlohmann/json>
- `include/picosha2.h` is MIT licensed, published at <https://github.com/okdshin/PicoSHA2>
