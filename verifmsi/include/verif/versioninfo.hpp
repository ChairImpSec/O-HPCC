// SPDX-FileCopyrightText: 2026 Frederik Reiter
// SPDX-License-Identifier: GPL-3.0-only

#ifndef VERIF_VERSIONINFO_HPP
#define VERIF_VERSIONINFO_HPP

#include <string>
#include <vector>

#include "verif/config.hpp"
#include "verif/parser.hpp"

namespace verif {

// Prints build and runtime information about the CLI and the embedded VerifMSI++ library.
void printVersions(const std::vector<std::string> & argv, const std::string & configPath,
                     const PortAttrConfig & cfg);

// Prints metadata about the loaded configuration and parsed netlist.
void printInputSummary(const PortAttrConfig & cfg, const ParsedNetlist & parsed);

// sha256sum of a filepath.
std::string sha256File(const std::string & path);

// Current UTC time in ISO 8601 format.
std::string utcTimestamp();

} // namespace verif

#endif // VERIF_VERSIONINFO_HPP
