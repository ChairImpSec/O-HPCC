package gadgets.hpcc

import synthesis.SynopsysDesignCompilerConfig
import spinal.core._
import spinal.core.sim._

object Config {
  def spinal = SpinalConfig(
    targetDirectory = "hw/gen/hpcc/rtl",
    defaultConfigForClockDomains = ClockDomainConfig(
      resetActiveLevel = HIGH
    ),
    onlyStdLogicVectorAtTopLevelIo = false
  )

  def dc = SynopsysDesignCompilerConfig(
    targetDirectory = "hw/gen/hpcc/gate",
    dontUseCells = SynopsysDesignCompilerConfig.proleadDontUseCells
  )

  def prolead = HPCCProlead(
    targetDirectory = "prolead",
    numberOfSimulations = 1000000000L,
    numberOfSimulationsPerStep = 10000000L,
    numberOfSimulationsPerWrite = 100000000L
  )

  def sim = SimConfig.withConfig(spinal)
}
