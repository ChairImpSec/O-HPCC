package ciphers.prince

import ciphers.CipherProlead
import synthesis.SynopsysDesignCompilerConfig
import prolead.PerformanceConfig
import spinal.core._
import spinal.core.sim.SimConfig

object Config {
  def spinal = SpinalConfig(
    targetDirectory = "hw/gen/prince/rtl",
    defaultConfigForClockDomains = ClockDomainConfig(
      resetActiveLevel = HIGH
    ),
    onlyStdLogicVectorAtTopLevelIo = false,
    bitVectorWidthMax = 99999
  )

  def dc = SynopsysDesignCompilerConfig(
    targetDirectory = "hw/gen/prince/gate",
    dontUseCells = SynopsysDesignCompilerConfig.proleadDontUseCells,
    compileOpt = false
  )

  def prolead = CipherProlead[PRINCE](
    targetDirectory = "prolead",
    zeroVectorCiphertext = BigInt("818665aa0d02dfda", 16),
    numberOfSimulations = 100000000L,
    numberOfSimulationsPerStep = 1000000L,
    numberOfSimulationsPerWrite = 10000000L,
    relaxedModel = true
  )

  val proleadPerf = PerformanceConfig(
    maxNumberOfThreads = "all",
    minimizeProbingSets = "aggressive",
    compactDistributions = true
  )

  def sim = SimConfig.withConfig(spinal)
}
