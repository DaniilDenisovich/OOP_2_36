package colonists.tournament;

import java.util.List;
import java.util.Objects;


public record TournamentReport(
        int totalMatches,
        long finishedMatches,
        double averageMatchMoves,
        List<StrategyStats> leaderboard
) {
    public TournamentReport {
        leaderboard = List.copyOf(Objects.requireNonNull(leaderboard, "Таблица лидеров не может быть null"));
    }
}