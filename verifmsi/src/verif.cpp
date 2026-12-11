// SPDX-FileCopyrightText: 2026 Frederik Reiter
// SPDX-License-Identifier: GPL-3.0-only

#include <chrono>
#include <exception>
#include <iomanip>
#include <iostream>
#include <string>
#include <vector>

#include "verif/config.hpp"
#include "verif/parser.hpp"
#include "verif/versioninfo.hpp"
#include "verif/utils.hpp"
#include "verif_msi_pp.hpp"

using namespace verif;

namespace {

void printUsage(const char * argv0) {
    std::cout << "Usage: " << argv0 << " <config_file>\n"
              << "\n"
              << "Options:\n"
              << "  -h, --help             Show this help message.\n"
              << "\n"
              << "Input/output attribute formats:\n"
              << "  random | public\n"
              << "  <var>_<share>    (e.g., 0_1)\n"
              << "  <var>_[hi:lo]    (e.g., 0_[2:0])\n"
              << "  [hi:lo]_<share>    (e.g., [7:0]_0 - multiple variables from one share)\n"
              << "\n"
              << "Configuration JSON:\n"
              << "  {\n"
              << "    \"netlist\": \"path/to/netlist.json\",\n"
              << "    \"top_module\": \"my_top_module\",\n"
              << "    \"inputs\": {\n"
              << "      \"in_a\": \"0_[1:0]\",\n"
              << "      \"in_b\": \"1_[1:0]\"\n"
              << "    },\n"
              << "    \"outputs\": {\n"
              << "      \"out\": \"0_[1:0]\"\n"
              << "    },\n"
              << "    \"security\": [\n"
              << "      { \"property\": \"ni\", \"order\": 2, \"glitches\": false },\n"
              << "      { \"property\": \"pini\", \"order\": 1, \"glitches\": true, \"allow_false_positives\": true }\n"
              << "    ]\n"
              << "  }\n"
              << "\n"
              << "Every notion in 'security' is verified in order; [] skips verification.\n"
              << "The exit code is 1 if any notion fails.\n"
              << "\n"
              << "Supported security properties:\n"
              << "  ni, sni, pini, opini, rni\n";
}

void printFinished(std::chrono::steady_clock::time_point start) {
    std::chrono::duration<double> elapsed = std::chrono::steady_clock::now() - start;
    std::cout << "Finished at " << utcTimestamp() << " after " << std::fixed
              << std::setprecision(3) << elapsed.count() << " s.\n";
}

SecurityProperty toLibraryProperty(SecurityProp prop) {
    switch (prop) {
        case SecurityProp::TPS:   return TPS;
        case SecurityProp::NI:    return NI;
        case SecurityProp::SNI:   return SNI;
        case SecurityProp::PINI:  return PINI;
        case SecurityProp::OPINI: return OPINI;
        case SecurityProp::RNI:   return RNI;
    }
    throw ParserError("Unsupported security property.");
}

} // namespace

int main(int argc, char ** argv) {
    std::string configPath;

    for (int i = 1; i < argc; ++i) {
        std::string arg = argv[i];
        if (arg == "-h" || arg == "--help") {
            printUsage(argv[0]);
            return 0;
        }
        if (configPath.empty() && arg[0] != '-') {
            configPath = arg;
            continue;
        }
        std::cerr << "Error: unrecognized argument '" << arg << "'.\n";
        printUsage(argv[0]);
        return 1;
    }

    if (configPath.empty()) {
        std::cerr << "Error: missing config file.\n";
        printUsage(argv[0]);
        return 1;
    }

    try {
        const auto start = std::chrono::steady_clock::now();
        PortAttrConfig cfg = loadAttrConfig(configPath);
        printVersions(std::vector<std::string>(argv, argv + argc), configPath, cfg);

        ParsedNetlist parsed = parseYosysJson(cfg);
        printInputSummary(cfg, parsed);

        if (cfg.security.empty()) {
            std::cout << "No security notions configured, skipping verification.\n";
            printFinished(start);
            return 0;
        }

        std::cout << "=== Verification ===\n";
        size_t nbFailed = 0;
        for (size_t i = 0; i < cfg.security.size(); ++i) {
            const auto & sec = cfg.security[i];
            const std::string desc = describeSecurity(sec);
            std::cout << "[" << i + 1 << "/" << cfg.security.size() << "] Verifying " << desc
                      << "...\n";

            int32_t nbCheck = 0;
            int32_t nbLeak = checkSecurity(sec.order, sec.withGlitches, toLibraryProperty(sec.property),
                                           parsed.outputs, !sec.allowFalsePositives, &nbCheck);

            if (nbLeak == 0) {
                std::cout << "✓ " << desc << ": verified. (" << nbCheck << " checks)\n";
            } else {
                std::cout << "✗ " << desc << ": FAILED. " << nbLeak << " leakages found. ("
                          << nbCheck << " checks)\n";
                nbFailed += 1;
            }
        }

        std::cout << "=== Summary ===\n";
        if (nbFailed == 0) {
            std::cout << "✓ All " << cfg.security.size() << " security notions verified.\n";
        } else {
            std::cout << "✗ " << nbFailed << " of " << cfg.security.size()
                      << " security notions FAILED.\n";
        }
        printFinished(start);
        return nbFailed == 0 ? 0 : 1;

    } catch (const ParserError & e) {
        std::cerr << "Error: " << e.what() << "\n";
        return 1;
    } catch (const std::exception & e) {
        std::cerr << "Error: " << e.what() << "\n";
        return 1;
    }

    return 0;
}
