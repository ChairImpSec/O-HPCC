package gadgets.hpcc

import prolead._
import spinal.core._

case class HPCCProlead(
    targetDirectory: String,
    numberOfSimulations: Long = 1000000000L,
    numberOfSimulationsPerStep: Long = 10000000L,
    numberOfSimulationsPerWrite: Long = 100000000L
) extends ProleadConfigWriter[HPCC](
      targetDirectory,
      numberOfSimulations,
      numberOfSimulationsPerStep,
      numberOfSimulationsPerWrite
    ) {

  def generateProleadConfig(
      gen: SpinalReport[HPCC],
      performanceConfig: PerformanceConfig
  ): ProleadConfig = {
    val hpcc = gen.toplevel
    val shareSignals: List[Signal] = (0 until hpcc.g.numShares).toList.flatMap { i =>
      val aSignals = (0 until hpcc.g.numZ).map { n =>
        Signal(hpcc.io.a(n)(i).getName() + "[0]", s"group_in$i[$n]")
      }
      val bSignal = Signal(hpcc.io.b(i).getName() + "[0]", s"group_in$i[${hpcc.g.numZ}]")
      val cSignal = Signal(hpcc.io.c(i).getName() + "[0]", s"group_in$i[${hpcc.g.numZ + 1}]")
      aSignals :+ bSignal :+ cSignal
    }

    val randomSignal = Signal(
      name = s"${hpcc.io.random.getName()}[${hpcc.g.numRandom.value - 1}:0]",
      value = s"${hpcc.g.numRandom.value}'b" + ("$" * hpcc.g.numRandom.value)
    )
    val allSignals = shareSignals :+ randomSignal

    val outputShares = (0 until hpcc.g.numShares).toList.map { i =>
      val ports = (hpcc.io.z.map { o => s"${o(i).getName()}[0]" }).mkString(",")
      val withY = if (hpcc.g.hasYPort) s"$ports,${hpcc.io.y(i).getName()}[0]" else ports
      s"{$withY}"
    }

    ProleadConfig(
      performance = performanceConfig,
      simulation = SimulationConfig(
        outputShares = outputShares,
        numberOfClockCycles = 2,
        alwaysRandomInputs = List.empty,
        inputSequence = List(InputStep(signals = allSignals)),
        numberOfSimulations = numberOfSimulations,
        numberOfSimulationsPerStep = numberOfSimulationsPerStep,
        numberOfSimulationsPerWrite = numberOfSimulationsPerWrite
      ),
      hardware = HardwareConfig(clockSignalName = hpcc.clockDomain.clock.getName()),
      sideChannelAnalysis = SideChannelAnalysisConfig(
        order = hpcc.g.numShares - 1,
        notion = hpcc.g.notion.toString.toLowerCase,
        transitionalLeakage = false,
        relaxedModel = false,
        clockCycles = List("2")
      )
    )
  }
}
