package ciphers

import prolead._
import spinal.core._

case class CipherProlead[T <: Cipher](
    targetDirectory: String,
    zeroVectorCiphertext: BigInt,
    numberOfSimulations: Long = 1000000000L,
    numberOfSimulationsPerStep: Long = 10000000L,
    numberOfSimulationsPerWrite: Long = 100000000L,
    relaxedModel: Boolean = false
) extends ProleadConfigWriter[T](
      targetDirectory,
      numberOfSimulations,
      numberOfSimulationsPerStep,
      numberOfSimulationsPerWrite
    ) {

  def generateProleadConfig(
      gen: SpinalReport[T],
      performanceConfig: PerformanceConfig
  ): ProleadConfig = {
    val cipher = gen.toplevel
    val groups = List(
      s"${cipher.stateSize.value}'b" + "$" * cipher.stateSize.value,
      s"${cipher.stateSize.value}'b" + "0" * cipher.stateSize.value
    )
    val expectedOutput = List(
      s"${cipher.stateSize.value}'b" + "$" * cipher.stateSize.value,
      s"${cipher.stateSize.value}'b" +
        zeroVectorCiphertext.toString(2).reverse.padTo(cipher.stateSize.value, '0').reverse
    )
    val random = List(s"io_random[${cipher.io.random.getWidth - 1}:0]")
    val outputShares = cipher.io.output.payload.indices.toList.map { i =>
      s"io_output_payload_$i[${cipher.stateSize.value - 1}:0]"
    }

    val keyInit = cipher.io.key.indices.map(i =>
      Signal(
        s"io_key_$i[${cipher.keySize.value - 1}:0]",
        s"${cipher.keySize.value}'b" + "0" * cipher.keySize.value
      )
    )
    val ptInit = cipher.io.input.payload.indices.map(i =>
      Signal(
        s"io_input_payload_$i[${cipher.stateSize.value - 1}:0]",
        s"group_in$i[${cipher.stateSize.value - 1}:0]"
      )
    )

    val ctrlInit = IndexedSeq(Signal("io_input_valid", "1'b1"), Signal("reset", "1'b0"))
    val ctrlGo = IndexedSeq(Signal("io_input_valid", "1'b0"))

    val inputSequence =
      List(InputStep(signals = (keyInit ++ ptInit ++ ctrlInit).toList), InputStep(signals = ctrlGo.toList))

    ProleadConfig(
      performance = performanceConfig,
      simulation = SimulationConfig(
        groups = Some(groups),
        outputShares = outputShares,
        expectedOutput = Some(expectedOutput),
        numberOfClockCycles = cipher.latency.value.toInt + 1,
        alwaysRandomInputs = random,
        inputSequence = inputSequence,
        numberOfSimulations = numberOfSimulations,
        numberOfSimulationsPerStep = numberOfSimulationsPerStep,
        numberOfSimulationsPerWrite = numberOfSimulationsPerWrite
      ),
      hardware = HardwareConfig(clockSignalName = cipher.clockDomain.clock.getName()),
      sideChannelAnalysis = SideChannelAnalysisConfig(
        order = cipher.io.input.payload.size - 1,
        notion = "probing security",
        transitionalLeakage = true,
        relaxedModel = relaxedModel,
        clockCycles = List(s"2-${cipher.latency.value + 1}")
      )
    )
  }
}
