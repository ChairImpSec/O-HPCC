// SPDX-FileCopyrightText: 2026 Frederik Reiter
// SPDX-License-Identifier: GPL-3.0-only

#include "verif/parser.hpp"
#include "verif/utils.hpp"
#include "json.hpp"
#include <fstream>
#include <map>
#include <set>
#include <unordered_map>
#include <unordered_set>
#include <functional>

namespace verif {

using json = nlohmann::json;

ParsedNetlist parseYosysJson(const PortAttrConfig & cfg) {
    std::ifstream f(cfg.netlistPath);
    if (!f.is_open()) {
        throw ParserError("Unable to open netlist file: " + cfg.netlistPath);
    }

    json data;
    try {
        f >> data;
    } catch (const json::parse_error & e) {
        throw ParserError(std::string("Invalid JSON in netlist: ") + e.what());
    }

    if (!data.contains("modules") || !data["modules"].contains(cfg.topModule)) {
        throw ParserError("Top module '" + cfg.topModule + "' not found in netlist.");
    }

    const auto & module = data["modules"][cfg.topModule];

    ParsedNetlist parsed;
    parsed.creator = data.value("creator", "");
    parsed.moduleCount = static_cast<int>(data["modules"].size());

    std::unordered_map<int, HWElement *> netState;
    std::unordered_map<int, int> randomIndex;
    std::map<int, std::set<int>> sharesPerVar;
    std::vector<std::tuple<int, PortAttr>> inputBindings;
    std::vector<int> randomBindings;
    std::vector<int> publicBindings;

    for (const auto & [portName, portData] : module["ports"].items()) {
        if (portData["direction"] != "input") {
            continue;
        }
        parsed.inputPorts += 1;
        parsed.inputBits += static_cast<int>(portData["bits"].size());

        int offset = portData.value("offset", 0);
        bool upto = portData.value("upto", 0) == 1;

        std::string baseAttr = "";
        auto baseIt = cfg.inputs.find(portName);
        if (baseIt != cfg.inputs.end()) {
            baseAttr = baseIt->second;
        }

        for (size_t bitIndex = 0; bitIndex < portData["bits"].size(); ++bitIndex) {
            const auto & netId = portData["bits"][bitIndex];
            if (netId.is_string()) {
                throw ParserError("Unexpected string net id on input port '" + portName +
                                  "'.");
            }

            int verilogBitIndex = upto ? (offset + portData["bits"].size() - 1 - bitIndex) : (offset + bitIndex);

            std::string attr = baseAttr;
            std::string bitKey = portName + "[" + std::to_string(verilogBitIndex) + "]";
            auto bitIt = cfg.inputs.find(bitKey);
            if (bitIt != cfg.inputs.end()) {
                attr = bitIt->second;
            }

            if (attr.empty()) {
                throw ParserError("Missing input port attribute for '" + bitKey +
                                  "' or base port '" + portName + "' in config file.");
            }

            PortAttr portAttr = parsePortAttr(attr, static_cast<int>(bitIndex), portName);

            int nid = netId.get<int>();
            if (portAttr.kind == PortKind::Random) {
                randomBindings.push_back(nid);
                continue;
            }
            if (portAttr.kind == PortKind::Public) {
                publicBindings.push_back(nid);
                continue;
            }

            sharesPerVar[portAttr.varIndex].insert(portAttr.shareIndex);
            inputBindings.emplace_back(nid, portAttr);
        }
    }

    std::unordered_map<int, std::vector<Node *>> shareNodes;
    for (const auto & [varIdx, indices] : sharesPerVar) {
        int nbShares = ensureContiguous(indices, "input shares for variable " +
                                                      std::to_string(varIdx));
        Node & secret = symbol("s" + std::to_string(varIdx), 'S', 1);
        shareNodes[varIdx] = getRealShares(secret, nbShares);
        parsed.inputSharesPerVar[varIdx] = nbShares;
    }

    int randomCount = 0;
    for (int nid : randomBindings) {
        if (netState.contains(nid)) {
            throw ParserError("Duplicate input binding for net id " + std::to_string(nid));
        }
        Node & rnd = symbol("r" + std::to_string(randomCount), 'M', 1);
        netState[nid] = &inputGate(rnd);
        randomIndex[nid] = randomCount;
        randomCount += 1;
    }

    int publicCount = 0;
    for (int nid : publicBindings) {
        if (netState.contains(nid)) {
            throw ParserError("Duplicate input binding for net id " + std::to_string(nid));
        }
        Node & pub = symbol("p" + std::to_string(publicCount), 'P', 1);
        netState[nid] = &inputGate(pub);
        publicCount += 1;
    }

    for (const auto & [nid, portAttr] : inputBindings) {
        if (netState.contains(nid)) {
            throw ParserError("Duplicate input binding for net id " + std::to_string(nid));
        }
        netState[nid] = &inputGate(*shareNodes[portAttr.varIndex][portAttr.shareIndex]);
    }

    HWElement & const0 = inputGate(constant(0, 1));
    HWElement & const1 = inputGate(constant(1, 1));

    // Cycle-accurate model: the circuit is unrolled lazily over clock cycles.
    // value(net, k) is the HW element holding the value of a net in cycle k:
    //  - a register output in cycle k is its D input in cycle k - 1;
    //  - a combinational cell in cycle k reads its inputs in cycle k;
    //  - a random input is a fresh mask in every cycle (r<i> in cycle 0, r<i>_d<k>
    //    in cycle k), shares and public inputs are held constant.
    // Only the (net, cycle) pairs needed by the outputs are built. A cell evaluated
    // in several cycles on the same input elements (e.g. share-only logic) is built
    // once, so separate copies -- and probes -- only exist for differing values.
    std::unordered_map<int, std::string> netDriver;
    for (const auto & [cellName, cell] : module["cells"].items()) {
        for (const auto & [portName, direction] : cell["port_directions"].items()) {
            if (direction != "output") {
                continue;
            }
            for (const auto & netId : cell["connections"][portName]) {
                if (netId.is_number_integer()) {
                    netDriver[netId.get<int>()] = cellName;
                }
            }
        }
    }

    // Data inputs of a cell (the register clock is ignored), by port name.
    auto cellInputs = [&](const json & cell) {
        std::map<std::string, json> ins;
        for (const auto & [portName, direction] : cell["port_directions"].items()) {
            if (direction == "input" && portName != "C") {
                ins.emplace(portName, cell["connections"][portName][0]);
            }
        }
        return ins;
    };

    // Cycle of a net: the number of registers between the inputs and the net. Nets
    // without register in their cone (cycle 0) are available in every cycle. Only
    // pipelined designs are supported: the register-derived inputs of a cell must
    // all belong to the same cycle.
    std::unordered_map<int, int> netCycle;
    std::unordered_set<int> visiting;
    std::function<int(const json &)> cycleOf = [&](const json & conn) -> int {
        if (!conn.is_number_integer() || !netDriver.contains(conn.get<int>())) {
            return 0;
        }
        int nid = conn.get<int>();
        if (auto it = netCycle.find(nid); it != netCycle.end()) {
            return it->second;
        }
        if (!visiting.insert(nid).second) {
            throw ParserError("Cycle detected in netlist (feedback loops are not supported).");
        }
        const std::string & cellName = netDriver[nid];
        const auto & cell = module["cells"][cellName];
        int c = 0;
        for (const auto & [portName, in] : cellInputs(cell)) {
            int ci = cycleOf(in);
            if (ci != 0 && c != 0 && ci != c) {
                throw ParserError("Cell '" + cellName + "' combines values of clock cycles " +
                                  std::to_string(c) + " and " + std::to_string(ci) +
                                  ": non-pipelined designs are not supported.");
            }
            c = std::max(c, ci);
        }
        if (cell["type"] == "$_DFF_P_") {
            c += 1;
        }
        visiting.erase(nid);
        netCycle[nid] = c;
        return c;
    };

    std::map<std::pair<int, int>, HWElement *> randomInCycle;
    std::map<std::pair<int, int>, HWElement *> netValue;
    std::map<std::pair<std::string, std::vector<HWElement *>>, HWElement *> cellValue;

    std::function<HWElement *(const json &, int, const std::string &)> value =
        [&](const json & conn, int k, const std::string & context) -> HWElement * {
        if (conn.is_string()) {
            std::string s = conn.get<std::string>();
            if (s == "0") return &const0;
            if (s == "1") return &const1;
            throw ParserError("Unexpected string net id '" + s + "' in " + context + ".");
        }
        if (!conn.is_number_integer()) {
            throw ParserError("Unexpected net id type in " + context + ".");
        }
        int nid = conn.get<int>();
        if (randomIndex.contains(nid) && k != 0) {
            HWElement *& rnd = randomInCycle[{nid, k}];
            if (rnd == NULL) {
                rnd = &inputGate(symbol("r" + std::to_string(randomIndex[nid]) + "_d" +
                                        std::to_string(k), 'M', 1));
            }
            return rnd;
        }
        if (netState.contains(nid)) {
            return netState[nid];
        }
        if (!netDriver.contains(nid)) {
            throw ParserError("Unknown net id " + std::to_string(nid) + " in " + context + ".");
        }
        if (auto it = netValue.find({nid, k}); it != netValue.end()) {
            return it->second;
        }

        const std::string & cellName = netDriver[nid];
        const auto & cell = module["cells"][cellName];
        std::string gateType = cell["type"];
        int inputCycle = gateType == "$_DFF_P_" ? k - 1 : k;
        std::map<std::string, HWElement *> in;
        std::vector<HWElement *> key;
        for (const auto & [portName, net] : cellInputs(cell)) {
            in[portName] = value(net, inputCycle, cellName + "." + portName);
            key.push_back(in[portName]);
        }

        HWElement *& hwe = cellValue[{cellName, key}];
        if (hwe == NULL) {
            if (gateType == "$_AND_") {
                hwe = &andGate(*in.at("A"), *in.at("B"));
            } else if (gateType == "$_OR_") {
                hwe = &orGate(*in.at("A"), *in.at("B"));
            } else if (gateType == "$_XOR_") {
                hwe = &xorGate(*in.at("A"), *in.at("B"));
            } else if (gateType == "$_NOT_") {
                hwe = &notGate(*in.at("A"));
            } else if (gateType == "$_DFF_P_") {
                hwe = &Register(*in.at("D"));
            } else {
                throw ParserError("Unsupported Yosys gate type '" + gateType + "' in cell '" +
                                  cellName + "'.");
            }
        }
        netValue[{nid, k}] = hwe;
        return hwe;
    };

    std::map<int, std::map<int, HWElement *>> outputsByVar;
    for (const auto & [portName, portData] : module["ports"].items()) {
        if (portData["direction"] != "output") {
            continue;
        }
        parsed.outputPorts += 1;
        parsed.outputBits += static_cast<int>(portData["bits"].size());

        int offset = portData.value("offset", 0);
        bool upto = portData.value("upto", 0) == 1;

        std::string baseAttr = "";
        auto baseIt = cfg.outputs.find(portName);
        if (baseIt != cfg.outputs.end()) {
            baseAttr = baseIt->second;
        }

        for (size_t bitIndex = 0; bitIndex < portData["bits"].size(); ++bitIndex) {
            const auto & netId = portData["bits"][bitIndex];
            if (netId.is_string() && netId.get<std::string>() == "x") {
                throw ParserError("Output port '" + portName + "' bit " +
                                  std::to_string(bitIndex) + " is undriven (x).");
            }

            int verilogBitIndex = upto ? (offset + portData["bits"].size() - 1 - bitIndex) : (offset + bitIndex);

            std::string attr = baseAttr;
            std::string bitKey = portName + "[" + std::to_string(verilogBitIndex) + "]";
            auto bitIt = cfg.outputs.find(bitKey);
            if (bitIt != cfg.outputs.end()) {
                attr = bitIt->second;
            }

            if (attr.empty()) {
                throw ParserError("Missing output port attribute for '" + bitKey +
                                  "' or base port '" + portName + "' in config file.");
            }

            PortAttr portAttr = parsePortAttr(attr, static_cast<int>(bitIndex), portName);
            if (portAttr.kind != PortKind::Share) {
                throw ParserError("Output port '" + portName + "' must be a share.");
            }

            int varIdx = portAttr.varIndex;
            int shareIdx = portAttr.shareIndex;

            if (varIdx < 0) {
                throw ParserError("Output port '" + portName + "' has an invalid variable index.");
            }

            auto & shareMap = outputsByVar[varIdx];
            if (shareMap.contains(shareIdx)) {
                throw ParserError("Duplicate output for variable " + std::to_string(varIdx) +
                                  " share " + std::to_string(shareIdx) + ".");
            }
            shareMap[shareIdx] = value(netId, cycleOf(netId),
                                       portName + "[" + std::to_string(bitIndex) + "]");
        }
    }

    parsed.randomCount = randomCount;
    parsed.publicCount = publicCount;
    for (const auto & [varIdx, shareMap] : outputsByVar) {
        std::set<int> indices;
        for (const auto & [shareIdx, hwe] : shareMap) {
            indices.insert(shareIdx);
        }
        int nbShares = ensureContiguous(indices, "output shares for variable " +
                                                      std::to_string(varIdx));

        std::vector<HWElement *> shares;
        shares.reserve(nbShares);
        for (int i = 0; i < nbShares; ++i) {
            shares.push_back(shareMap.at(i));
        }
        parsed.outputs.push_back(shares);
        parsed.outputSharesPerVar[varIdx] = nbShares;
    }

    return parsed;
}

} // namespace verif
