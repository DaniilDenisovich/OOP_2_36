package colonists.tournament;

import java.util.List;
import java.util.Objects;

/**
 * Итоговый результат одной завершённой турнирной партии.
 *
 * @param matchIndex         порядковый номер партии в турнире (0..N-1)
 * @param seed               зерно генератора случайных чисел этой партии
 * @param finished           {@code true}, если партия завершилась победой до исчерпания лимита ходов
 * @param winnerStrategyName название победившей стратегии (или {@code null}, если победитель не определён)
 * @param winnerPlayerId     ID победившего игрока (или {@code null})
 * @param totalMoves         общее количество ходов, сделанных в партии
 * @param participants       список итоговых показателей всех участников партии
 */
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