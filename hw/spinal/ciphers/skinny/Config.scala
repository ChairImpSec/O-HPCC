package ciphers.skinny

import ciphers.CipherProlead
import synthesis.SynopsysDesignCompilerConfig
import prolead.PerformanceConfig
import spinal.core._
import spinal.core.sim.SimConfig

object Config {
  def spinal = SpinalConfig(
    targetDirectory = "hw/gen/skinny/rtl",
    defaultConfigForClockDomains = ClockDomainConfig(
      resetActiveLevel = HIGH
    ),
    onlyStdLogicVectorAtTopLevelIo = false
  )

  def dc = SynopsysDesignCompilerConfig(
    targetDirectory = "hw/gen/skinny/gate",
    dontUseCells = SynopsysDesignCompilerConfig.proleadDontUseCells,
    compileOpt = false
  )

  def prolead = CipherProlead[SKINNY64](
    targetDirectory = "prolead",
    zeroVectorCiphertext = BigInt("65d7cff50b2bf5b8", 16),
    numberOfSimulations = 100000000L,
    numberOfSimulationsPerStep = 1000000L,
    numberOfSimulationsPerWrite = 10000000L
  )

  val proleadPerf = PerformanceConfig(
    maxNumberOfThreads = "all",
    minimizeProbingSets = "aggressive",
    compactDistributions = true
  )

  def sim = SimConfig.withConfig(spinal)
}
