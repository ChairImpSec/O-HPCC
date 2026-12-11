// SPDX-FileCopyrightText: 2026 Frederik Reiter
// SPDX-License-Identifier: GPL-3.0-only

#ifndef VERIF_CONFIG_HPP
#define VERIF_CONFIG_HPP

#include <string>
#include <vector>
#include <unordered_map>

namespace verif {

enum class PortKind {
    Share,
    Random,
    Public,
};

struct PortAttr {
    PortKind kind;
    int varIndex = -1;
    int shareIndex = -1;
};

enum class SecurityProp {
    TPS,
    NI,
    SNI,
    PINI,
    OPINI,
    RNI,
};

struct SecurityConfig {
    SecurityProp property;
    int order = 1;
    bool withGlitches = false;
    bool allowFalsePositives = false;
};

struct PortAttrConfig {
    std::string netlistPath;
    std::string topModule;
    std::unordered_map<std::string, std::string> inputs;
    std::unordered_map<std::string, std::string> outputs;
    // Security notions to verify, in order. Empty means verification is skipped.
    std::vector<SecurityConfig> security;
};

PortAttr parsePortAttr(const std::string & rawAttr, int bitIndex, const std::string & portName);

SecurityProp parseSecurityProperty(const std::string & prop);

std::string propToString(SecurityProp prop);

// Human-readable description, e.g. "OPINI, order 1, with glitches".
std::string describeSecurity(const SecurityConfig & sec);

PortAttrConfig loadAttrConfig(const std::string & path);

} // namespace verif

#endif // VERIF_CONFIG_HPP
