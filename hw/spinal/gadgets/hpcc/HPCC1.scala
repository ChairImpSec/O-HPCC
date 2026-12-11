package gadgets.hpcc

import spinal.core._

import scala.language.postfixOps

case class HPCC1(g: HPCCSpec) extends Component {
  require(g.numShares == 2, "HPCC1 must be instantiated for 2 shares")
  val io = HPCCIo(g)

  private val masks = new Area {
    val beta = io.nextRandom
    val sigma = io.nextRandom
    val tau = io.nextRandom
    val theta = io.nextNRandom(g.numZ)
    val kappa = g.hasYPort generate io.nextRandom
  }

  private val pipelined = new Area {
    val a = RegNext(io.a)
    val b = RegNext(io.b)
    val c = RegNext(io.c)
  }

  private val blinded = new Area {
    val b = io.b.map(bi => RegNext(bi ^ masks.beta))
    val c = io.c.map(ci => RegNext(ci ^ masks.sigma))
    val bc = (io.b zip io.c).map { case (bi, ci) =>
      RegNext(g.mul(bi, ci) ^ masks.tau)
    }
  }

  private val partial_z = (0 to 1).map { i =>
    g.mul(pipelined.b(i), pipelined.c(i) ^ blinded.c(1 - i)) ^
      g.mul(pipelined.c(i), blinded.b(1 - i)) ^
      blinded.bc(1 - i)
  }

  private val partial_corr = (0 to 1).map { i =>
    g.mul(io.b(i), masks.sigma) ^
      g.mul(io.c(i), masks.beta) ^
      masks.tau
  }

  for (n <- 0 until g.numZ) {
    for (i <- 0 to 1) {
      val corr = RegNext(g.mul(io.a(n)(i), partial_corr(i)) ^ masks.theta(n))
      io.z(n)(i) := g.mul(pipelined.a(n)(i), partial_z(i)) ^ corr
    }
  }

  g.hasYPort generate {
    io.y(0) := partial_z(0) ^ RegNext(partial_corr(0) ^ masks.kappa)
    io.y(1) := RegNext(masks.kappa)
  }
}
