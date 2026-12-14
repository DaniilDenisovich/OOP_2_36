package colonists.tournament;

import java.util.List;
import java.util.Objects;

public record MatchResult(
        int matchIndex,
        long seed,
        boolean finished,
        String winnerStrategyName,
        Integer winnerPlayerId,
        int totalMoves,
        List<MatchParticipantResult> participants
) {
    public MatchResult {
        participants = List.copyOf(Objects.requireNonNull(participants, "Список участников не может быть null"));
    }
}