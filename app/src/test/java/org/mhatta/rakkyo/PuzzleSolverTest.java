package org.mhatta.rakkyo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.concurrent.TimeUnit;

import com.subgraph.orchid.pow.PowPuzzle;
import com.subgraph.orchid.pow.PowSolution;
import com.subgraph.orchid.pow.PowSolver;

import org.junit.Test;

public class PuzzleSolverTest {
    private static PowPuzzle puzzle(int effort) {
        return new PowPuzzle(new byte[32], new byte[32], effort, new byte[16],
                System.nanoTime() + TimeUnit.SECONDS.toNanos(60));
    }

    @Test
    public void solvesWithEquiX() throws Exception {
        final PuzzleSolver solver = new PuzzleSolver();
        assertTrue(solver.supports(PowPuzzle.TYPE_V1));
        assertFalse(solver.supports("v2"));
        assertNotNull(solver.solve(puzzle(1)));
        assertFalse(solver.isSolving());
    }

    /** Also after the solver gave up or was interrupted. */
    @Test
    public void saysWhetherItIsSolving() throws Exception {
        final boolean[] during = new boolean[1];
        final boolean[] interrupt = new boolean[1];
        final int[] made = new int[1];
        final PuzzleSolver solver = new PuzzleSolver() {
            @Override
            PowSolver create() {
                made[0]++;
                final PuzzleSolver outer = this;
                return new PowSolver() {
                    @Override
                    public String getName() {
                        return "test";
                    }

                    @Override
                    public boolean supports(String type) {
                        return true;
                    }

                    @Override
                    public PowSolution solve(PowPuzzle p) throws InterruptedException {
                        during[0] = outer.isSolving();
                        if (interrupt[0]) {
                            throw new InterruptedException();
                        }
                        return null;
                    }
                };
            }
        };
        assertFalse(solver.isSolving());
        assertNull(solver.solve(puzzle(1)));
        assertTrue(during[0]);
        assertFalse(solver.isSolving());
        interrupt[0] = true;
        try {
            solver.solve(puzzle(1));
            fail();
        } catch (InterruptedException e) {
            assertFalse(solver.isSolving());
        }
        assertEquals(1, made[0]);
    }
}
