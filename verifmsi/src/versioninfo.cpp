// SPDX-FileCopyrightText: 2026 Frederik Reiter
// SPDX-License-Identifier: GPL-3.0-only

#include "verif/versioninfo.hpp"
#include "verif/utils.hpp"

#include "build_info.hpp"
#include "picosha2.h"
#include "verif_msi_pp.hpp"

#include <array>
#include <chrono>
#include <ctime>
#include <filesystem>
#include <fstream>
#include <iomanip>
#include <iostream>
#include <sstream>

namespace fs = std::filesystem;

namespace verif {

namespace {

constexpr int kLabelWidth = 24;

void field(const std::string & label, const std::string & value, int indent = 2) {
    std::cout << std::string(indent, ' ') << std::left
              << std::setw(kLabelWidth - indent) << label << ": " << value << "\n";
}

void printFile(const std::string & label, const std::string & path) {
    std::error_code ec;
    field(label, path);
    auto size = fs::file_size(path, ec);
    if (!ec) {
        field("size", std::to_string(size) + " bytes", 4);
    }
    field("sha256", sha256File(path), 4);
}

#define VERIF_STR_(x) #x
#define VERIF_STR(x) VERIF_STR_(x)

std::string libraryOptions() {
    std::ostringstream oss;
    oss << "MEMORY_STRATEGY="
        << (MEMORY_STRATEGY == DELETE_NODES ? "DELETE_NODES"
            : MEMORY_STRATEGY == KEEP_NODES ? "KEEP_NODES"
                                            : VERIF_STR(MEMORY_STRATEGY));
#define VERIF_OPT(name) oss << " " #name "=" VERIF_STR(name)
    VERIF_OPT(PROPAGATE_CST_ON_BUILD);
    VERIF_OPT(SIMPLIFY_EXTRACT_ON_BUILD);
    VERIF_OPT(BIT_EXP_ENABLE);
    VERIF_OPT(BIT_SIMPLIFY_PLUS);
    VERIF_OPT(EXTENDED_MERGE_CONCAT);
    VERIF_OPT(SEL_MSK_W_NON_MSKNG_OCC);
    VERIF_OPT(VERIF_REMOVE_CST_IN_ADD);
    VERIF_OPT(REM_SINGLE_INPUT_PROBES);
    VERIF_OPT(REM_REDUNDANT_PROBES);
    VERIF_OPT(BARTHE_OPT);
#undef VERIF_OPT
    return oss.str();
}

std::string compilerVersion() {
#if defined(__clang__)
    return "clang " __clang_version__;
#elif defined(__GNUC__)
    return "g++ " __VERSION__;
#else
    return "unknown";
#endif
}

// Summarises shares per variable, e.g. "2 (2 shares each)" or "3 (shares: 2, 2, 3)".
std::string sharesSummary(const std::map<int, int> & sharesPerVar) {
    std::ostringstream oss;
    oss << sharesPerVar.size();
    if (sharesPerVar.empty()) {
        return oss.str();
    }
    int first = sharesPerVar.begin()->second;
    bool uniform = true;
    for (const auto & [var, n] : sharesPerVar) {
        uniform = uniform && n == first;
    }
    if (uniform) {
        oss << " (" << first << " shares each)";
    } else {
        oss << " (shares:";
        for (const auto & [var, n] : sharesPerVar) {
            oss << " s" << var << "=" << n;
        }
        oss << ")";
    }
    return oss.str();
}

} // namespace

std::string sha256File(const std::string & path) {
    std::ifstream f(path, std::ios::binary);
    if (!f.is_open()) {
        throw ParserError("Unable to open file for hashing: " + path);
    }
    picosha2::hash256_one_by_one hasher;
    std::array<char, 1 << 16> buf;
    while (f.read(buf.data(), buf.size()) || f.gcount() > 0) {
        hasher.process(buf.begin(), buf.begin() + f.gcount());
    }
    hasher.finish();
    return picosha2::get_hash_hex_string(hasher);
}

std::string utcTimestamp() {
    std::time_t now = std::chrono::system_clock::to_time_t(std::chrono::system_clock::now());
    std::tm tm{};
    gmtime_r(&now, &tm);
    std::ostringstream oss;
    oss << std::put_time(&tm, "%Y-%m-%dT%H:%M:%SZ");
    return oss.str();
}

void printVersions(const std::vector<std::string> & argv, const std::string & configPath,
                     const PortAttrConfig & cfg) {
    std::string cmdline;
    for (const auto & a : argv) {
        cmdline += (cmdline.empty() ? "" : " ") + a;
    }

    std::cout << "=== Runtime Info ===\n";
    field("wrapper", VERIF_CLI_REV);
    field("verif_msi_pp", VERIFMSI_REV);
    field("verif_msi_pp options", libraryOptions());
    field("compiler", compilerVersion());
    field("started", utcTimestamp());
    field("command", cmdline);
    printFile("config", configPath);
    printFile("netlist", cfg.netlistPath);
}

void printInputSummary(const PortAttrConfig & cfg, const ParsedNetlist & parsed) {

    std::cout << "=== Configuration ===\n";
    field("top module", cfg.topModule);
    if (cfg.security.empty()) {
        field("security", "none (verification skipped)");
    }
    for (size_t i = 0; i < cfg.security.size(); ++i) {
        field("security[" + std::to_string(i) + "]", describeSecurity(cfg.security[i]));
    }
    field("input annotations", std::to_string(cfg.inputs.size()));
    field("output annotations", std::to_string(cfg.outputs.size()));

    std::cout << "=== Netlist ===\n";
    field("creator", parsed.creator.empty() ? "unknown" : parsed.creator);
    field("modules", std::to_string(parsed.moduleCount));
    field("input ports", std::to_string(parsed.inputPorts) + " (" + std::to_string(parsed.inputBits) +
                             " bits)");
    field("output ports", std::to_string(parsed.outputPorts) + " (" +
                              std::to_string(parsed.outputBits) + " bits)");
    field("secret inputs", sharesSummary(parsed.inputSharesPerVar));
    field("secret outputs", sharesSummary(parsed.outputSharesPerVar));
    field("random inputs", std::to_string(parsed.randomCount));
    field("public inputs", std::to_string(parsed.publicCount));
}

} // namespace verif
