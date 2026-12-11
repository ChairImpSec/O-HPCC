package ciphers.present

import ciphers.CipherProlead
import synthesis.SynopsysDesignCompilerConfig
import prolead.PerformanceConfig
import spinal.core._
import spinal.core.sim._

object Config {
  def spinal = SpinalConfig(
    targetDirectory = "hw/gen/present/rtl",
    defaultConfigForClockDomains = ClockDomainConfig(
      resetActiveLevel = HIGH
    ),
    onlyStdLogicVectorAtTopLevelIo = false
  )

  def dc = SynopsysDesignCompilerConfig(
    targetDirectory = "hw/gen/present/gate",
    dontUseCells = SynopsysDesignCompilerConfig.proleadDontUseCells,
    compileOpt = false
  )

  def prolead = CipherProlead[PRESENT](
    targetDirectory = "prolead",
    zeroVectorCiphertext = BigInt("5579C1387B228445", 16),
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
