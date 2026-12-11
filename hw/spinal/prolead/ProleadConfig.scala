package prolead

// This is the subset of the PROLEAD configuration that we need.
case class Signal(name: String, value: String)
case class InputStep(signals: List[Signal])
case class PerformanceConfig(
    maxNumberOfThreads: String,
    minimizeProbingSets: String,
    compactDistributions: Boolean
)
case class SimulationConfig(
    groups: Option[List[String]] = None,
    expectedOutput: Option[List[String]] = None,
    outputShares: List[String],
    numberOfClockCycles: Int,
    alwaysRandomInputs: List[String],
    inputSequence: List[InputStep],
    numberOfSimulations: Long,
    numberOfSimulationsPerStep: Long,
    numberOfSimulationsPerWrite: Long
)
case class HardwareConfig(clockSignalName: String)
case class SideChannelAnalysisConfig(
    order: Int,
    notion: String,
    transitionalLeakage: Boolean,
    relaxedModel: Boolean,
    clockCycles: List[String]
)
case class ProleadConfig(
    performance: PerformanceConfig,
    simulation: SimulationConfig,
    hardware: HardwareConfig,
    sideChannelAnalysis: SideChannelAnalysisConfig
)
