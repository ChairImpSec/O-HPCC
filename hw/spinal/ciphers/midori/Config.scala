package ciphers.midori

import ciphers.CipherProlead
import synthesis.SynopsysDesignCompilerConfig
import prolead.PerformanceConfig
import spinal.core._
import spinal.core.sim.SimConfig

object Config {
  def spinal = SpinalConfig(
    targetDirectory = "hw/gen/midori/rtl",
    defaultConfigForClockDomains = ClockDomainConfig(
      resetActiveLevel = HIGH
    ),
    onlyStdLogicVectorAtTopLevelIo = false
  )

  def dc = SynopsysDesignCompilerConfig(
    targetDirectory = "hw/gen/midori/gate",
    dontUseCells = SynopsysDesignCompilerConfig.proleadDontUseCells,
    compileOpt = false
  )

  def prolead = CipherProlead[Midori64](
    targetDirectory = "prolead",
    zeroVectorCiphertext = BigInt("3c9cceda2bbd449a", 16),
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
