set TOP_MODULE $env(TOP_MODULE)
set RTL_FILE_NAME $env(RTL_FILE_NAME)
set NETLIST_FILE_NAME $env(NETLIST_FILE_NAME)
set FLATTEN_BEFORE $env(FLATTEN_BEFORE)
set FLATTEN_AFTER $env(FLATTEN_AFTER)
set CLK_NAME $env(CLOCK_NAME)
set CLK_PERIOD $env(CLOCK_PERIOD)
set DONT_USE_CELLS $env(DONT_USE_CELLS)
set COMPILE_OPT $env(COMPILE_OPT)
set PRESERVE_MODULE_PORTS $env(PRESERVE_MODULE_PORTS)

#-----------------------------------------------------------------------------
# Resolve file paths
#-----------------------------------------------------------------------------

set PROJECT_DIR [pwd]
set RTL_FILE ${PROJECT_DIR}/${RTL_FILE_NAME}
set NETLIST_FILE ${PROJECT_DIR}/${NETLIST_FILE_NAME}

#-----------------------------------------------------------------------------
# Analyze and Elaborate
#-----------------------------------------------------------------------------

analyze -f verilog $RTL_FILE -lib WORK
elaborate $TOP_MODULE -lib WORK

set dc_shell_status [link]
if {$dc_shell_status != 1} {
    echo " "
    echo "-----------------------------------------------------------"
    echo "ERROR: elaborate failed. Design might have faults! "
    echo "-----------------------------------------------------------"
    exit
}

#-----------------------------------------------------------------------------
# Forbid some cells (e.g. for PROLEAD)
#-----------------------------------------------------------------------------

foreach cell [split $DONT_USE_CELLS ","] {
    set_dont_use [get_lib_cells NangateOpenCellLibrary/$cell]
}

#-----------------------------------------------------------------------------
# Set up parameters
#-----------------------------------------------------------------------------

if {$CLK_NAME != "0"} {
    create_clock -name $CLK_NAME -period $CLK_PERIOD [get_ports $CLK_NAME]
}
set_max_area 0

if {$PRESERVE_MODULE_PORTS == "1"} {
    set_boundary_optimization [get_designs *] false
}

#-----------------------------------------------------------------------------
# Compile
#-----------------------------------------------------------------------------

if {$FLATTEN_BEFORE == "1"} {
    ungroup -all -flatten
}
if {$COMPILE_OPT == "1"} {
    compile_ultra -no_autoungroup
} else {
    if {$PRESERVE_MODULE_PORTS != "1"} {
        set_boundary_optimization [get_designs *] false
    }
    compile -map_effort medium
}
if {$FLATTEN_AFTER == "1"} {
    ungroup -all -flatten
}
if {$PRESERVE_MODULE_PORTS == "1"} {
    remove_unconnected_ports -blast_buses [get_cells *]
} else {
    remove_unconnected_ports -blast_buses [get_cells -hier *]
}

#-----------------------------------------------------------------------------
# Check design
#-----------------------------------------------------------------------------

check_design
check_timing

#-----------------------------------------------------------------------------
# Report timing
#-----------------------------------------------------------------------------

if {$CLK_NAME != "0"} {
    report_timing -max_paths 1 -nworst 1 -delay_type max
}

#-----------------------------------------------------------------------------
# Print required area
#-----------------------------------------------------------------------------

set NAND_AREA_LIST [get_attribute {NangateOpenCellLibrary/NAND2_X1} area]; ""
set NAND_AREA [lindex $NAND_AREA_LIST 0]; ""
report_area -nosplit -hierarchy
echo "1 GE = $NAND_AREA"; ""

#-----------------------------------------------------------------------------
# Write Verilog netlist
#-----------------------------------------------------------------------------
change_names -rule verilog -hierarchy -verbose
write -format verilog -hierarchy -output $NETLIST_FILE

#-----------------------------------------------------------------------------
# Cleanup & Exit
#-----------------------------------------------------------------------------

remove_design -all
quit
