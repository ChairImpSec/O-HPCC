// SPDX-FileCopyrightText: 2026 Frederik Reiter
// SPDX-License-Identifier: GPL-3.0-only

#ifndef VERIF_UTILS_HPP
#define VERIF_UTILS_HPP

#include <string>
#include <set>
#include <stdexcept>

namespace verif {

struct ParserError : public std::runtime_error {
    using std::runtime_error::runtime_error;
};

std::string toLower(std::string s);
std::string trim(const std::string & s);
int ensureContiguous(const std::set<int> & indices, const std::string & label);

} // namespace verif

#endif // VERIF_UTILS_HPP
