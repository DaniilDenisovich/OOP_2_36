package colonists.tournament;

import java.util.List;
import java.util.Objects;

/**
 * Итоговый отчёт по серии турнирных партий.
 *
 * @param totalMatches      общее количество сыгранных партий
 * @param finishedMatches   количество партий, завершившихся победой одного из участников
 * @param averageMatchMoves средняя длительность партии в ходах
 * @param leaderboard       отсортированный рейтинг стратегий
 */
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