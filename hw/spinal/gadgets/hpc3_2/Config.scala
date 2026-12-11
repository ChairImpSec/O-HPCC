package gadgets.hpc3_2

import synthesis.SynopsysDesignCompilerConfig
import spinal.core._
import spinal.core.sim._

object Config {
  def spinal = SpinalConfig(
    targetDirectory = "hw/gen/hpc3_2/rtl",
    defaultConfigForClockDomains = ClockDomainConfig(
      resetActiveLevel = HIGH
    ),
    onlyStdLogicVectorAtTopLevelIo = false
  )

  def dc = SynopsysDesignCompilerConfig(
    targetDirectory = "hw/gen/hpc3_2/gate",
    dontUseCells = SynopsysDesignCompilerConfig.proleadDontUseCells
  )

  def sim = SimConfig.withConfig(spinal)
}
