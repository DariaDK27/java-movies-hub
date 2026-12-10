package ru.practicum.moviehub.http;

import com.google.gson.JsonParseException;
import com.sun.net.httpserver.HttpExchange;
import ru.practicum.moviehub.api.ErrorResponse;
import ru.practicum.moviehub.model.Movie;
import ru.practicum.moviehub.store.MoviesStore;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;

public class MoviesHandler extends BaseHttpHandler {
    private static final int MIN_YEAR = 1888;
    private static final int MAX_TITLE_LENGTH = 100;

    private final MoviesStore store;

    public MoviesHandler(MoviesStore store) {
        this.store = store;
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod();

        if ("GET".equals(method)) {
            handleGetAll(ex);
        } else if ("POST".equals(method)) {
            handlePost(ex);
        } else {
            ex.sendResponseHeaders(405, -1);
            ex.close();
        }
    }

    private void handleGetAll(HttpExchange ex) throws IOException {
        sendJson(ex, 200, gson.toJson(store.getAll()));
    }

    private void handlePost(HttpExchange ex) throws IOException {
        String contentType = ex.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !contentType.toLowerCase().startsWith("application/json")) {
            sendError(ex, 415, new ErrorResponse("Неподдерживаемый Content-Type"));
            return;
        }

        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Movie movie;
        try {
            movie = gson.fromJson(body, Movie.class);
        } catch (JsonParseException e) {
            movie = null;
        }
        if (movie == null) {
            sendError(ex, 400, new ErrorResponse("Некорректный JSON"));
            return;
        }

        List<String> details = validate(movie);
        if (!details.isEmpty()) {
            sendError(ex, 422, new ErrorResponse("Ошибка валидации", details));
            return;
        }

        Movie saved = store.add(movie);
        sendJson(ex, 201, gson.toJson(saved));
    }

    private List<String> validate(Movie movie) {
        List<String> details = new ArrayList<>();
        int maxYear = Year.now().getValue() + 1;

        String title = movie.getTitle();
        if (title == null || title.isBlank()) {
            details.add("название не должно быть пустым");
        } else if (title.length() > MAX_TITLE_LENGTH) {
            details.add("название не должно быть длиннее " + MAX_TITLE_LENGTH + " символов");
        }

        if (movie.getYear() < MIN_YEAR || movie.getYear() > maxYear) {
            details.add("год должен быть между " + MIN_YEAR + " и " + maxYear);
        }

        return details;
    }
}
