# SPDX-FileCopyrightText: 2026 Frederik Reiter
# SPDX-License-Identifier: GPL-3.0-only

VERIFMSI_DIR ?= verif_msi_pp
VERIFMSI_LIB := $(VERIFMSI_DIR)/libverif_msi_pp.a
VERIFMSI_CONFIG := $(VERIFMSI_DIR)/include/config.hpp

BUILD_DIR := build
SRC_DIR   := src

CC       ?= gcc
CXX      ?= g++
CXXFLAGS ?= -Wall -Wextra -std=c++20 -O3
PATCHED_CONFIG := $(abspath $(BUILD_DIR)/verif_msi_pp_config.hpp)

CPPFLAGS := -Iinclude -I$(VERIFMSI_DIR)/include -I$(BUILD_DIR) -include $(PATCHED_CONFIG)

# Revisions baked into the binary for version output.
# We exclude config.hpp from the "version" since this is reported separately.
git_rev = $(shell if git -C $(1) rev-parse HEAD >/dev/null 2>&1; then \
	echo "$$(git -C $(1) rev-parse HEAD)$$(git -C $(1) diff --quiet --ignore-submodules=dirty HEAD -- . $(2) || echo -dirty)"; \
	else echo unknown; fi)
VERIF_CLI_REV ?= $(call git_rev,.)
VERIFMSI_REV  ?= $(call git_rev,$(VERIFMSI_DIR),':(exclude)include/config.hpp')
BUILD_INFO    := $(BUILD_DIR)/build_info.hpp

SRCS := $(SRC_DIR)/verif.cpp \
        $(SRC_DIR)/config.cpp \
        $(SRC_DIR)/parser.cpp \
        $(SRC_DIR)/utils.cpp \
        $(SRC_DIR)/versioninfo.cpp

OBJS := $(SRCS:$(SRC_DIR)/%.cpp=$(BUILD_DIR)/%.o)
DEPS := $(OBJS:.o=.d)

TARGET := $(BUILD_DIR)/verif

.PHONY: all clean verif_msi_pp_build FORCE

all: $(TARGET)

$(TARGET): $(OBJS) $(VERIFMSI_LIB)
	@mkdir -p $(@D)
	$(CXX) $(CXXFLAGS) -o $@ $(OBJS) $(VERIFMSI_LIB)

$(VERIFMSI_LIB): verif_msi_pp_build

$(OBJS): $(PATCHED_CONFIG)

$(PATCHED_CONFIG): $(VERIFMSI_CONFIG)
	@mkdir -p $(@D)
	sed 's/^#define MEMORY_STRATEGY.*/#define MEMORY_STRATEGY         DELETE_NODES/' $< > $@
	@grep -q '^#define MEMORY_STRATEGY *DELETE_NODES' $@ || { echo "failed to patch $<" >&2; rm -f $@; exit 1; }

verif_msi_pp_build: $(PATCHED_CONFIG)
	# GCC 15: upstream tps.cpp uses std::find without including <algorithm>
	$(MAKE) -C $(VERIFMSI_DIR) BUILD_PYTHON=0 CC=$(CC) CXX=$(CXX) \
		INCLUDES="-Iinclude -include algorithm -include $(PATCHED_CONFIG)"

$(BUILD_INFO): FORCE
	@mkdir -p $(@D)
	@printf '#pragma once\n#define VERIF_CLI_REV "%s"\n#define VERIFMSI_REV "%s"\n' \
		'$(VERIF_CLI_REV)' '$(VERIFMSI_REV)' > $@.tmp
	@if cmp -s $@.tmp $@; then rm $@.tmp; else mv $@.tmp $@; fi

$(BUILD_DIR)/versioninfo.o: $(BUILD_INFO)

$(BUILD_DIR)/%.o: $(SRC_DIR)/%.cpp
	@mkdir -p $(@D)
	$(CXX) $(CXXFLAGS) $(CPPFLAGS) -MMD -MP -c $< -o $@

# Rebuild objects when headers they include change.
-include $(DEPS)

clean:
	rm -rf $(BUILD_DIR)
	$(MAKE) -C $(VERIFMSI_DIR) clean
