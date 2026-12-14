package colonists.io;

import colonists.engine.GameState;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;


public class GameStorage {

    private final ObjectMapper objectMapper;

    public GameStorage() {
        this.objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .enable(SerializationFeature.INDENT_OUTPUT);
    }


    public String toJson(GameState state) {
        Objects.requireNonNull(state, "Состояние партии не может быть null");
        GameSnapshot snapshot = GameSnapshot.fromState(state);
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException("Ошибка сериализации партии в JSON", e);
        }
    }


    public GameState fromJson(String json) {
        Objects.requireNonNull(json, "JSON-строка не может быть null");
        try {
            GameSnapshot snapshot = objectMapper.readValue(json, GameSnapshot.class);
            return snapshot.toGameState();
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException("Ошибка десериализации партии из JSON", e);
        }
    }

    public void saveToFile(GameState state, Path filePath) {
        Objects.requireNonNull(state, "Состояние партии не может быть null");
        Objects.requireNonNull(filePath, "Путь к файлу не может быть null");
        try {
            Path parent = filePath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(filePath, toJson(state), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось сохранить партию в файл: " + filePath, e);
        }
    }

    public GameState loadFromFile(Path filePath) {
        Objects.requireNonNull(filePath, "Путь к файлу не может быть null");
        try {
            String json = Files.readString(filePath, StandardCharsets.UTF_8);
            return fromJson(json);
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось загрузить партию из файла: " + filePath, e);
        }
    }
}