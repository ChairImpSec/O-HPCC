// SPDX-FileCopyrightText: 2026 Frederik Reiter
// SPDX-License-Identifier: GPL-3.0-only

#include "verif/config.hpp"
#include "verif/utils.hpp"
#include "json.hpp"
#include <fstream>
#include <regex>
#include <iostream>
#include <sstream>
#include <stdexcept>

namespace verif {

using json = nlohmann::json;

namespace {

int toIndex(const std::string & digits, const std::string & attr, const std::string & portName) {
    try {
        return std::stoi(digits);
    } catch (const std::out_of_range &) {
        throw ParserError("Index " + digits + " too large in attribute '" + attr + "' on port '" +
                          portName + "'.");
    }
}

} // namespace

PortAttr parsePortAttr(const std::string & rawAttr, int bitIndex, const std::string & portName) {
    std::string attr = trim(rawAttr);
    std::string lower = toLower(attr);

    if (lower == "random") {
        return {PortKind::Random};
    }
    if (lower == "public") {
        return {PortKind::Public};
    }

    // Format: <var>_<share> (e.g., 0_1)
    std::smatch match;
    static const std::regex singleShare(R"(^(\d+)_(\d+)$)");
    if (std::regex_match(attr, match, singleShare)) {
        return {PortKind::Share, toIndex(match[1].str(), attr, portName), toIndex(match[2].str(), attr, portName)};
    }

    // Format: <var>_[hi:lo] (e.g., 0_[7:0] -> Variable 0, Shares 7 down to 0)
    static const std::regex vecShare(R"(^(\d+)_\[(\d+):(\d+)\]$)");
    if (std::regex_match(attr, match, vecShare)) {
        int varIdx = toIndex(match[1].str(), attr, portName);
        int left = toIndex(match[2].str(), attr, portName);
        int right = toIndex(match[3].str(), attr, portName);
        int step = (left >= right) ? 1 : -1;
        int shareIdx = right + bitIndex * step;

        if (shareIdx < std::min(left, right) || shareIdx > std::max(left, right)) {
            std::ostringstream oss;
            oss << "Bit index " << bitIndex << " out of range for attribute '" << attr
                << "' on port '" << portName << "'.";
            throw ParserError(oss.str());
        }
        return {PortKind::Share, varIdx, shareIdx};
    }

    // Format: [hi:lo]_<share> (e.g., [7:0]_0 -> Variables 7 down to 0 using Share 0)
    static const std::regex vecBits(R"(^\[(\d+):(\d+)\]_(\d+)$)");
    if (std::regex_match(attr, match, vecBits)) {
        int left = toIndex(match[1].str(), attr, portName);
        int right = toIndex(match[2].str(), attr, portName);
        int shareIdx = toIndex(match[3].str(), attr, portName);

        int step = (left >= right) ? 1 : -1;
        int varIdx = right + bitIndex * step;

        if (varIdx < std::min(left, right) || varIdx > std::max(left, right)) {
            std::ostringstream oss;
            oss << "Bit index " << bitIndex << " out of variable range for attribute '" << attr
                << "' on port '" << portName << "'.";
            throw ParserError(oss.str());
        }
        return {PortKind::Share, varIdx, shareIdx};
    }

    std::ostringstream oss;
    oss << "Unsupported port attribute '" << attr << "' on port '" << portName
        << "'. Supported formats: random, public, <var>_<share>, "
        << "<var>_[hi:lo], [hi:lo]_<share>.";
    throw ParserError(oss.str());
}

SecurityProp parseSecurityProperty(const std::string & prop) {
    std::string lower = toLower(prop);
    if (lower == "tps") return SecurityProp::TPS;
    if (lower == "ni") return SecurityProp::NI;
    if (lower == "sni") return SecurityProp::SNI;
    if (lower == "pini") return SecurityProp::PINI;
    if (lower == "opini") return SecurityProp::OPINI;
    if (lower == "rni") return SecurityProp::RNI;

    throw ParserError("Unknown security property: " + prop + ". "
                      "Supported: ni, sni, pini, opini, rni.");
}

std::string propToString(SecurityProp prop) {
    switch (prop) {
        case SecurityProp::TPS: return "TPS";
        case SecurityProp::NI: return "NI";
        case SecurityProp::SNI: return "SNI";
        case SecurityProp::PINI: return "PINI";
        case SecurityProp::OPINI: return "OPINI";
        case SecurityProp::RNI: return "RNI";
    }
    return "UNKNOWN";
}

std::string describeSecurity(const SecurityConfig & sec) {
    return propToString(sec.property) + ", order " + std::to_string(sec.order) +
           (sec.withGlitches ? ", with glitches" : ", without glitches") +
           (sec.allowFalsePositives ? ", allowing false positives" : "");
}

PortAttrConfig loadAttrConfig(const std::string & path) {
    std::ifstream f(path);
    if (!f.is_open()) {
        throw ParserError("Unable to open config file: " + path);
    }
    json cfg;
    try {
        f >> cfg;
    } catch (const json::parse_error & e) {
        throw ParserError(std::string("Invalid JSON in config: ") + e.what());
    }

    PortAttrConfig config;

    if (cfg.contains("netlist") && cfg["netlist"].is_string()) {
        config.netlistPath = cfg["netlist"].get<std::string>();
    } else {
        throw ParserError("Config must specify a 'netlist' file path.");
    }

    if (cfg.contains("top_module") && cfg["top_module"].is_string()) {
        config.topModule = cfg["top_module"].get<std::string>();
    } else {
        throw ParserError("Config must specify a 'top_module' string.");
    }

    auto loadSection = [&](const std::string & key, std::unordered_map<std::string, std::string> & dst) {
        if (!cfg.contains(key)) {
            return;
        }
        if (!cfg[key].is_object()) {
            throw ParserError("Config section '" + key + "' must be a JSON object.");
        }
        for (auto & [name, value] : cfg[key].items()) {
            if (!value.is_string()) {
                throw ParserError("Attribute value for '" + name + "' must be a string.");
            }
            dst[name] = value.get<std::string>();
        }
    };

    loadSection("inputs", config.inputs);
    loadSection("outputs", config.outputs);

    if (!cfg.contains("security")) {
        throw ParserError("Config must specify 'security' as an array of security notions "
                          "(use [] to skip verification).");
    }
    if (!cfg["security"].is_array()) {
        throw ParserError("Config section 'security' must be a JSON array.");
    }
    for (size_t i = 0; i < cfg["security"].size(); ++i) {
        const auto & sec = cfg["security"][i];
        const std::string where = "security[" + std::to_string(i) + "]";
        if (!sec.is_object()) {
            throw ParserError(where + " must be a JSON object.");
        }
        SecurityConfig sc;
        if (sec.contains("property")) {
            if (!sec["property"].is_string()) {
                throw ParserError(where + ".property must be a string.");
            }
            sc.property = parseSecurityProperty(sec["property"].get<std::string>());
            if (sc.property == SecurityProp::TPS) {
                throw ParserError(where + ": TPS is not supported, as it requires explicit "
                                  "secret variables and masks instead of shares.");
            }
        } else {
            throw ParserError(where + " must specify 'property'.");
        }
        if (sec.contains("order")) {
            if (!sec["order"].is_number_integer()) {
                throw ParserError(where + ".order must be an integer.");
            }
            sc.order = sec["order"].get<int>();
            if (sc.order < 1) {
                throw ParserError(where + ".order must be at least 1.");
            }
        }
        if (sec.contains("glitches")) {
            if (!sec["glitches"].is_boolean()) {
                throw ParserError(where + ".glitches must be a boolean.");
            }
            sc.withGlitches = sec["glitches"].get<bool>();
        }
        if (sec.contains("allow_false_positives")) {
            if (!sec["allow_false_positives"].is_boolean()) {
                throw ParserError(where + ".allow_false_positives must be a boolean.");
            }
            sc.allowFalsePositives = sec["allow_false_positives"].get<bool>();
        }
        config.security.push_back(sc);
    }

    return config;
}

} // namespace verif
