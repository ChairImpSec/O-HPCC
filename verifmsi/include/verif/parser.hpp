// SPDX-FileCopyrightText: 2026 Frederik Reiter
// SPDX-License-Identifier: GPL-3.0-only

#ifndef VERIF_PARSER_HPP
#define VERIF_PARSER_HPP

#include <map>
#include <string>
#include <vector>
#include "verif/config.hpp"
#include "verif_msi_pp.hpp"

namespace verif {

struct ParsedNetlist {
    std::vector<std::vector<HWElement *>> outputs;
    std::string creator;
    int moduleCount = 0;
    int inputPorts = 0;
    int inputBits = 0;
    int outputPorts = 0;
    int outputBits = 0;
    int randomCount = 0;
    int publicCount = 0;
    std::map<int, int> inputSharesPerVar;
    std::map<int, int> outputSharesPerVar;
};

ParsedNetlist parseYosysJson(const PortAttrConfig & cfg);

} // namespace verif

#endif // VERIF_PARSER_HPP
