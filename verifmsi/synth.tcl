# SPDX-FileCopyrightText: 2026 Frederik Reiter
# SPDX-License-Identifier: GPL-3.0-only

set IN_FILES       [regexp -all -inline {\S+} $::env(IN_FILES)]
set TOP_MODULE     $::env(TOP_MODULE)
set OUT_FILE       $::env(OUT_FILE)

yosys read_verilog {*}$IN_FILES
yosys synth -top $TOP_MODULE -flatten
yosys abc -g AND,OR,XOR
yosys dffunmap
yosys opt
yosys clean
yosys write_json $OUT_FILE
