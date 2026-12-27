package org.mhatta.rakkyo;

import java.util.concurrent.atomic.AtomicInteger;

import com.subgraph.orchid.pow.PowPuzzle;
import com.subgraph.orchid.pow.PowSolution;
import com.subgraph.orchid.pow.PowSolver;

/**
 * The solver of onion services' puzzles (proof of work) that Orchid is
 * given: orchid-pow's Equi-X, made at the first puzzle, since it keeps
 * 2.3 MB of working memory and most services ask for none.  It says
 * whether a puzzle is being solved, so that Home can tell what the wait
 * and the battery are for (audit G4).  Pure Java so that it can be tested
 * on the JVM.
 */
class PuzzleSolver implements PowSolver {
    /**
     * The highest effort to solve at (TorConfig#setOnionServicePowMaxEffort),
     * instead of Tor's 10000.  The time grows with the effort and varies a
     * lot: at 10000 it is about 80 seconds on average on one desktop core,
     * so several minutes on a phone, where Orchid gives up after three and
     * goes on without a proof, which a service under attack serves last.
     * At 2000 a phone core four times slower takes about a minute on
     * average, and seldom three.  A service that asks for more is given a
     * proof of this effort, which still comes before those without one.
     */
    static final int MAX_EFFORT = 2000;

    private final AtomicInteger solving = new AtomicInteger();
    private PowSolver solver;

    @Override
    public String getName() {
        return "Equi-X (Java)";
    }

    @Override
    public boolean supports(String type) {
        return PowPuzzle.TYPE_V1.equals(type);
    }

    @Override
    public PowSolution solve(PowPuzzle puzzle) throws InterruptedException {
        solving.incrementAndGet();
        try {
            return get().solve(puzzle);
        } finally {
            solving.decrementAndGet();
        }
    }

    /** Whether a puzzle is being solved, or waits for its turn.  Any thread. */
    boolean isSolving() {
        return solving.get() > 0;
    }

    private synchronized PowSolver get() {
        if (solver == null) {
            solver = create();
        }
        return solver;
    }

    /** For tests. */
    PowSolver create() {
        return new com.subgraph.orchid.equix.EquiXPowSolver();
    }
}
