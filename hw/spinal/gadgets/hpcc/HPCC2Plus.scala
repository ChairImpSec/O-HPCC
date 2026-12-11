package gadgets.hpcc

import spinal.core._
import spinal.lib._

import scala.language.postfixOps

case class HPCC2PlusMasks(g: HPCCSpec, hpcc: HPCCIo) extends HPCCMasks(g, hpcc) {
  val beta = new3D
  val betaPrime = new3D
  val sigma = new3D
  val sigmaPrime = new3D
  val epsilon = new3D
  val epsilonPrime = new3D
  val tau = new2D
  val theta = Vec(new2D, g.numZ)
  val kappa = Vec(g.F, g.numShares)

  beta := createSymmetric3DMatrix(swapOn3rdDim = false)
  betaPrime := createSymmetric3DMatrix(swapOn3rdDim = true)
  sigma := createSymmetric3DMatrix(swapOn3rdDim = true)
  sigmaPrime := createSymmetric3DMatrix(swapOn3rdDim = false)
  epsilon := createSymmetric3DMatrix(swapOn3rdDim = false)
  epsilonPrime := createSymmetric3DMatrix(swapOn3rdDim = true)
  tau := createSymmetric2DMatrix

  for (i <- 0 until g.numZ) {
    theta(i) := createSymmetric2DMatrix
  }
  for (i <- 1 until g.numShares) {
    if (g.hasYPort) {
      kappa(i) := hpcc.nextRandom
    }
  }
}

case class HPCC2Plus(g: HPCCSpec) extends Component {
  require(g.numShares > 2, "HPCC2Plus must be instantiated for at least 3 shares")
  val io = HPCCIo(g)

  private val masks = HPCC2PlusMasks(g, io)

  private def distinct1D(skips: Int*) = (0 until g.numShares).filterNot(skips.contains)

  private def distinct2D(skips: Int*) = for {
    j <- 0 until g.numShares
    if !skips.contains(j)
    k <- 0 until g.numShares
    if !skips.contains(k) && j != k
  } yield (j, k)

  private def kTilde(i: Int, j: Int): Int = {
    val next = (j + 1) % g.numShares
    if (next == i) (j + 2) % g.numShares else next
  }

  private val pipelined = new Area {
    val a = RegNext(io.a)
    val b = RegNext(io.b)
    val c = RegNext(io.c)
  }

  private val blinded = new Area {
    val b = Vec(Vec(Vec(g.F, g.numShares), g.numShares), g.numShares)
    val c = Vec(Vec(Vec(g.F, g.numShares), g.numShares), g.numShares)
    for (i <- 0 until g.numShares) {
      for ((j, k) <- distinct2D(i)) {
        b(i)(j)(k) := RegNext(io.b(j) ^ masks.beta(i)(j)(k) ^ masks.betaPrime(i)(j)(k))
        c(i)(j)(k) := RegNext(io.c(k) ^ masks.sigma(i)(j)(k) ^ masks.sigmaPrime(i)(j)(k))
      }
    }
  }

  private val partial_z = for (i <- 0 until g.numShares) yield {
    val b_part = distinct1D(i)
      .map(j => blinded.b(i)(j)(kTilde(i, j)))
      .reduceBalancedTree(_ ^ _)

    val c_part = distinct1D(i)
      .map(j => blinded.c(i)(kTilde(i, j))(j))
      .reduceBalancedTree(_ ^ _)

    val cross_part = distinct2D(i)
      .map { case (j, k) => g.mul(blinded.b(i)(j)(k), blinded.c(i)(j)(k)) }
      .reduceBalancedTree(_ ^ _)

    g.mul(pipelined.b(i), pipelined.c(i) ^ c_part) ^
      g.mul(pipelined.c(i), b_part) ^
      cross_part
  }

  private val partial_corr = for (i <- 0 until g.numShares) yield {
    val tau_corr = distinct1D(i)
      .map(j => {
        val same_domain_mul = g.mul(io.b(j), io.c(j))
        val corr_three_domain_muls = distinct1D(i, j)
          .map(k => {
            val corr_b = g.mul(io.b(j) ^ masks.betaPrime(i)(j)(k), masks.sigmaPrime(i)(j)(k))
            val corr_c = g.mul(io.c(j) ^ masks.sigma(i)(k)(j), masks.betaPrime(i)(k)(j))
            corr_b ^ corr_c
          })
          .reduceBalancedTree(_ ^ _)

        RegNext(masks.tau(i)(j) ^ same_domain_mul ^ corr_three_domain_muls)
      })
      .reduceBalancedTree(_ ^ _)

    val epsilon_corr = distinct2D(i)
      .map {
        case (j, k) => {
          val corr_b = g.mul(io.b(j) ^ masks.beta(i)(j)(k), masks.sigma(i)(j)(k))
          val corr_c = g.mul(io.c(j) ^ masks.sigmaPrime(i)(k)(j), masks.beta(i)(k)(j))
          RegNext(corr_b ^ corr_c ^ masks.epsilon(i)(j)(k) ^ masks.epsilonPrime(i)(j)(k))
        }
      }
      .reduceBalancedTree(_ ^ _)

    tau_corr ^ epsilon_corr
  }

  private val partial_inner_last_corr = Vec(Vec(g.F, g.numShares), g.numShares)
  for {
    i <- 0 until g.numShares
    j <- 0 until g.numShares
    if i != j
  } {
    val corr_two_dom_b = g.mul(io.b(i), masks.sigma(i)(kTilde(i, j))(j) ^ masks.sigmaPrime(i)(kTilde(i, j))(j))
    val corr_two_dom_c = g.mul(io.c(i), masks.beta(i)(j)(kTilde(i, j)) ^ masks.betaPrime(i)(j)(kTilde(i, j)))
    val corr_epsilon = distinct1D(i, j)
      .map(k => masks.epsilon(i)(j)(k) ^ masks.epsilonPrime(i)(k)(j))
      .reduceBalancedTree(_ ^ _)

    partial_inner_last_corr(i)(j) := corr_two_dom_b ^ corr_two_dom_c ^ corr_epsilon ^ masks.tau(i)(j)
  }

  for (n <- 0 until g.numZ) {
    for (i <- 0 until g.numShares) {
      val theta_corr = distinct1D(i)
        .map(j => RegNext(g.mul(io.a(n)(i), partial_inner_last_corr(i)(j)) ^ masks.theta(n)(i)(j)))
        .reduceBalancedTree(_ ^ _)

      io.z(n)(i) := g.mul(pipelined.a(n)(i), partial_z(i) ^ partial_corr(i)) ^ theta_corr
    }
  }

  g.hasYPort generate {
    val y0_corr = distinct1D(0)
      .map(j => RegNext(partial_inner_last_corr(0)(j) ^ masks.kappa(j)))
      .reduceBalancedTree(_ ^ _)
    io.y(0) := partial_z(0) ^ partial_corr(0) ^ y0_corr
    io.y(1 until g.numShares) := RegNext(masks.kappa(1 until g.numShares))
  }
}
