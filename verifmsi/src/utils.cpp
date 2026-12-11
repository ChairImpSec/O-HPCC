// SPDX-FileCopyrightText: 2026 Frederik Reiter
// SPDX-License-Identifier: GPL-3.0-only

#include "verif/utils.hpp"
#include <algorithm>
#include <cctype>
#include <sstream>

namespace verif {

std::string toLower(std::string s) {
    std::transform(s.begin(), s.end(), s.begin(),
                   [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    return s;
}

std::string trim(const std::string & s) {
    const auto isSpace = [](unsigned char c) { return std::isspace(c); };
    size_t start = 0;
    while (start < s.size() && isSpace(s[start])) {
        start++;
    }
    size_t end = s.size();
    while (end > start && isSpace(s[end - 1])) {
        end--;
    }
    return s.substr(start, end - start);
}

int ensureContiguous(const std::set<int> & indices, const std::string & label) {
    if (indices.empty()) {
        throw ParserError("No indices provided for " + label + ".");
    }
    int minIdx = *indices.begin();
    int maxIdx = *indices.rbegin();
    if (minIdx != 0 || static_cast<int>(indices.size()) != maxIdx + 1) {
        std::ostringstream oss;
        oss << "Non-contiguous indices for " << label << ": [";
        bool first = true;
        for (int v : indices) {
            if (!first) {
                oss << ", ";
            }
            oss << v;
            first = false;
        }
        oss << "] (expected 0.." << maxIdx << ").";
        throw ParserError(oss.str());
    }
    return maxIdx + 1;
}

} // namespace verif
