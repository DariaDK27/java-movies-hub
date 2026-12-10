package ru.practicum.moviehub.http;

import com.google.gson.JsonParseException;
import com.sun.net.httpserver.HttpExchange;
import ru.practicum.moviehub.api.ErrorResponse;
import ru.practicum.moviehub.model.Movie;
import ru.practicum.moviehub.store.MoviesStore;


import java.util.Optional;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;

public class MoviesHandler extends BaseHttpHandler {
    public static final String MOVIES_PATH = "/movies";
    public static final String MOVIES_PATH_WITH_SLASH = "/movies/";
    public static final String METHOD_GET = "GET";
    public static final String METHOD_POST = "POST";
    public static final String METHOD_DELETE = "DELETE";

    private static final int MIN_YEAR = 1888;
    private static final int MAX_TITLE_LENGTH = 100;

    private final MoviesStore store;

    public MoviesHandler(MoviesStore store) {
        this.store = store;
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getPath();

        if (path.equals(MOVIES_PATH) || path.equals(MOVIES_PATH_WITH_SLASH)) {
            if (METHOD_GET.equals(method)) {
                handleGetAll(ex);
            } else if (METHOD_POST.equals(method)) {
                handlePost(ex);
            } else {
                sendMethodNotAllowed(ex);
            }
            return;
        }

        if (path.startsWith(MOVIES_PATH_WITH_SLASH)) {
            String idPath = path.substring(MOVIES_PATH_WITH_SLASH.length());
            if (METHOD_GET.equals(method)) {
                handleGetById(ex, idPath);
            } else if (METHOD_DELETE.equals(method)) {
                handleDelete(ex, idPath);
            } else {
                sendMethodNotAllowed(ex);
            }
            return;
        }

        sendError(ex, 404, new ErrorResponse("Не найдено"));
    }

    private void handleGetAll(HttpExchange ex) throws IOException {
        String yearParam = getQueryParam(ex, "year");

        if (yearParam == null) {
            sendJson(ex, 200, gson.toJson(store.getAll()));
            return;
        }

        Integer year = parseId(yearParam);
        if (year == null) {
            sendError(ex, 400, new ErrorResponse("Некорректный параметр запроса — 'year'"));
            return;
        }

        sendJson(ex, 200, gson.toJson(store.getByYear(year)));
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

    private void handleGetById(HttpExchange ex, String idPart) throws IOException {
        Integer id = parseId(idPart);
        if (id == null) {
            sendError(ex, 400, new ErrorResponse("Некорректный ID"));
            return;
        }

        Optional<Movie> movie = store.getById(id);
        if (movie.isEmpty()) {
            sendError(ex, 404, new ErrorResponse("Фильм не найден"));
            return;
        }

        sendJson(ex, 200, gson.toJson(movie.get()));
    }

    private void handleDelete(HttpExchange ex, String idPart) throws IOException {
        Integer id = parseId(idPart);
        if (id == null) {
            sendError(ex, 400, new ErrorResponse("Некорректный ID"));
            return;
        }

        if (!store.delete(id)) {
            sendError(ex, 404, new ErrorResponse("Фильм не найден"));
            return;
        }

        sendNoContent(ex);
    }

    private Integer parseId(String idPart) {
        try {
            return Integer.parseInt(idPart);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String getQueryParam(HttpExchange ex, String name) {
        String query = ex.getRequestURI().getQuery();
        if (query == null) {
            return null;
        }
        for (String pair : query.split("&")) {
            String[] keyValue = pair.split("=", 2);
            if (keyValue[0].equals(name)) {
                return keyValue.length > 1 ? keyValue[1] : "";
            }
        }
        return null;
    }
}
