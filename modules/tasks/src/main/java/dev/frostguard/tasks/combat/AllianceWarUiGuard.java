package dev.frostguard.tasks.combat;

/**
 * Solo→Rally may run only after Alliance War is proven open. The home War icon
 * is also visible on World, so a missing icon is not proof that War UI is up.
 */
final class AllianceWarUiGuard {

    enum State {
        OPEN,
        REOPEN,
        BLOCKED
    }

    private AllianceWarUiGuard() {
    }

    static State decide(boolean warTitleFound, boolean homeWarButtonFound) {
        if (warTitleFound) {
            return State.OPEN;
        }
        if (homeWarButtonFound) {
            return State.REOPEN;
        }
        return State.BLOCKED;
    }

    static boolean mayTapWarTabs(State state) {
        return state == State.OPEN;
    }
}
