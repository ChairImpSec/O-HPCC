package gadgets.hpcc

import spinal.core._

abstract class HPCCMasks(g: HPCCSpec, hpcc: HPCCIo) extends Area {
  protected def new2D = Vec(Vec(g.F, g.numShares), g.numShares)
  protected def new3D = Vec(Vec(Vec(g.F, g.numShares), g.numShares), g.numShares)

  protected def create2DMatrix = new Area {
    val mat = new2D
    for (j <- 0 until g.numShares) {
      for (i <- 0 until g.numShares) {
        if (i != j)
          mat(i)(j) := hpcc.nextRandom
      }
    }
  }.mat

  protected def create3DMatrix = new Area {
    val mat = new3D
    for (k <- 0 until g.numShares) {
      for (j <- 0 until g.numShares) {
        for (i <- 0 until g.numShares) {
          if (i != j && i != k && j != k)
            mat(i)(j)(k) := hpcc.nextRandom
        }
      }
    }
  }.mat

  protected def createSymmetric2DMatrix = new Area {
    val mat = new2D
    for (j <- 0 until g.numShares) {
      for (i <- 0 until j) {
        val rand = hpcc.nextRandom
        mat(i)(j) := rand
        mat(j)(i) := rand
      }
    }
  }.mat

  protected def createSymmetric3DMatrix(swapOn3rdDim: Boolean) = new Area {
    val mat = new3D
    for (k <- 0 until g.numShares) {
      for (j <- 0 until g.numShares) {
        for (i <- 0 until j) {
          if (i != k && j != k) {
            val rand = hpcc.nextRandom
            if (swapOn3rdDim) {
              mat(i)(k)(j) := rand
              mat(j)(k)(i) := rand
            } else {
              mat(i)(j)(k) := rand
              mat(j)(i)(k) := rand
            }
          }
        }
      }
    }
  }.mat
}
