package gadgets.hpcc

import gadgets.masked_mul._
import prolead.PerformanceConfig
import spinal.core._

import scala.language.postfixOps

class HPCCSpec(
    numShares: Int,
    val numZ: Int,
    val hasYPort: Boolean,
    bitWidth: BitCount = 1 bits,
    mul: (Bits, Bits) => Bits = (x, y) => x & y,
    notion: SecurityNotion.T = SecurityNotion.Pini
) extends MaskedMulSpec(numShares, bitWidth, mul, notion) {
  require(numZ > 0, "HPCC must make at least one Z output")
  def numRandom: BitCount = {
    val w = bitWidth.value
    val n = numShares
    notion match {
      case SecurityNotion.Pini =>
        val num_random = if (n == 2) {
          w * (3 + numZ + (if (hasYPort) 1 else 0))
        } else {
          w * (6 * cube + (numZ + 1) * quad
            + (if (hasYPort) 1 else 0) * (n - 1))
        }
        num_random bits
      case SecurityNotion.OPini =>
        val num_random = if (n == 2) {
          w * (9 + numZ * 2 + (if (hasYPort) 2 else 0))
        } else {
          w * (16 * cube + (numZ * 4) * quad
            + (if (hasYPort) 4 else 0) * (n - 1))
        }
        num_random bits
    }
  }

  def fileName: String =
    f"HPCC_${notion}_${bitWidth.value}bits_${numShares}shares_${numZ}z" + (if (hasYPort) "_y" else "")
}

case class HPCCIo(g: HPCCSpec) extends Bundle {
  val a = in(Vec(g.sharedF, g.numZ))
  val b = in(g.sharedF)
  val c = in(g.sharedF)
  val random = in(Bits(g.numRandom))
  val z = out(Vec(g.sharedF, g.numZ))
  val y = out(g.hasYPort generate g.sharedF)

  private var randIdx = 0

  def nextRandom: Bits = {
    require(randIdx + g.bitWidth.value <= g.numRandom.value)
    val res = random(randIdx, g.bitWidth)
    randIdx += g.bitWidth.value
    res
  }

  def nextNRandom(n: Int): Vec[Bits] = {
    val step = n * g.bitWidth.value
    require(randIdx + step <= g.numRandom.value, "ran out of fresh randomness")
    val res = random(randIdx until randIdx + step)
    randIdx += step
    res.subdivideIn(n slices)
  }
}

case class HPCC(g: HPCCSpec) extends Component {
  val io = HPCCIo(g)

  io <> ((g.notion, g.numShares) match {
    case (SecurityNotion.Pini, 2)  => HPCC1(g).io
    case (SecurityNotion.Pini, _)  => HPCC2Plus(g).io
    case (SecurityNotion.OPini, 2) => OHPCC1(g).io
    case (SecurityNotion.OPini, _) => OHPCC2Plus(g).io
  })
}

object HPCCSyn extends App {
  val genOnly = args.contains("gen-only")

  case class Job(width: Int, numShares: Int, numZ: Int, hasYPort: Boolean, notion: SecurityNotion.T)

  // F_2 sweep: m in {1, 2, 4} cubic outputs, optional y byproduct, both security notions.
  val f2Sweep = for {
    numShares <- 2 to 4
    numZ <- Seq(1, 2, 4)
    hasYPort <- Seq(false, true)
    notion <- Seq(SecurityNotion.Pini, SecurityNotion.OPini)
  } yield Job(width = 1, numShares = numShares, numZ = numZ, hasYPort = hasYPort, notion = notion)

  // Multi-field sweep: Pini baseline (single Z output) in F_2^2 and F_2^4.
  // F_2 itself is already covered by the F_2 sweep above.
  val fieldSweep = for {
    numShares <- 2 to 4
    width <- Seq(2, 4)
  } yield Job(width = width, numShares = numShares, numZ = 1, hasYPort = false, notion = SecurityNotion.Pini)

  val jobs = (f2Sweep ++ fieldSweep).distinct

  for (job <- jobs) {
    val proleadPerfCfg = PerformanceConfig(
      maxNumberOfThreads = "all",
      minimizeProbingSets = "aggressive",
      compactDistributions = job.numShares != 2
    )
    val cfg = new HPCCSpec(
      numShares = job.numShares,
      numZ = job.numZ,
      hasYPort = job.hasYPort,
      bitWidth = job.width bits,
      mul = GaloisField.mulForWidth(job.width),
      notion = job.notion
    )
    val gen = Config.spinal.copy(netlistFileName = f"${cfg.fileName}.v").generateVerilog(HPCC(cfg))
    if (!genOnly) {
      Config.dc.synthesizeVerilog(gen)
      Config.prolead.writeProleadConfig(gen, Config.dc.targetDirectory, proleadPerfCfg)
    }
  }
}
