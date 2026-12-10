package ru.practicum.moviehub.http;

import com.google.gson.Gson;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.practicum.moviehub.api.ErrorResponse;
import ru.practicum.moviehub.model.Movie;
import ru.practicum.moviehub.store.MoviesStore;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Year;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

public class MoviesApiTest {

    private static final String BASE = "http://localhost:8080";
    private static final String CT_JSON = "application/json; charset=UTF-8";
    private static final Gson gson = new Gson();

    private static MoviesServer server;
    private static HttpClient client;
    private static MoviesStore store;

    @BeforeAll
    static void beforeAll() {
        store = new MoviesStore();
        server = new MoviesServer(store, 8080);
        server.start();

        client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();
    }

    @BeforeEach
    void beforeEach() {
        store.clear();
    }

    @AfterAll
    static void afterAll() {
        if (server != null) {
            server.stop();
        }
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE + path))
                .GET()
                .build();
        return client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> delete(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE + path))
                .DELETE()
                .build();
        return client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> send(String method, String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE + path))
                .method(method, HttpRequest.BodyPublishers.noBody())
                .build();
        return client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> postMovie(String json, String contentType) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE + MoviesHandler.MOVIES_PATH))
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
        return client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> postMovie(String json) throws Exception {
        return postMovie(json, CT_JSON);
    }

    private String movieJson(String title, int year) {
        return gson.toJson(new Movie(title, year));
    }

    private void assertValidationError(HttpResponse<String> resp) {
        assertEquals(422, resp.statusCode(), "Ожидается 422 при ошибке валидации");
        assertEquals(CT_JSON, resp.headers().firstValue("Content-Type").orElse(""));
        ErrorResponse error = gson.fromJson(resp.body(), ErrorResponse.class);
        assertEquals("Ошибка валидации", error.getError());
        assertNotNull(error.getDetails(), "Должно быть поле details");
        assertFalse(error.getDetails().isEmpty(), "details не должен быть пустым");
    }

    @Test
    void getMovies_whenEmpty_returnsEmptyArray() throws Exception {
        HttpResponse<String> resp = get(MoviesHandler.MOVIES_PATH);

        assertEquals(200, resp.statusCode(), "GET /movies должен вернуть 200");

        String contentTypeHeaderValue = resp.headers().firstValue("Content-Type").orElse("");
        assertEquals(CT_JSON, contentTypeHeaderValue, "Content-Type должен содержать формат данных и кодировку");

        String body = resp.body().trim();
        assertTrue(body.startsWith("[") && body.endsWith("]"), "Ожидается JSON-массив");
    }

    @Test
    void getMovies_afterPost_returnsAddedMovies() throws Exception {
        postMovie(movieJson("Прибытие поезда", 1896));
        postMovie(movieJson("Начало", 2010));

        HttpResponse<String> resp = get(MoviesHandler.MOVIES_PATH);

        assertEquals(200, resp.statusCode());
        List<Movie> movies = gson.fromJson(resp.body(), new ListOfMoviesTypeToken().getType());
        assertEquals(2, movies.size(), "Должно вернуться 2 фильма");
        assertEquals("Прибытие поезда", movies.get(0).getTitle());
        assertEquals("Начало", movies.get(1).getTitle());
    }

    @Test
    void postMovie_valid_returns201AndCreatedMovie() throws Exception {
        HttpResponse<String> resp = postMovie(movieJson("Начало", 2010));

        assertEquals(201, resp.statusCode(), "POST /movies должен вернуть 201");
        assertEquals(CT_JSON, resp.headers().firstValue("Content-Type").orElse(""));

        Movie created = gson.fromJson(resp.body(), Movie.class);
        assertTrue(created.getId() > 0, "Фильму должен быть присвоен id");
        assertEquals("Начало", created.getTitle());
        assertEquals(2010, created.getYear());
    }


    @Test
    void postMovie_tooLongTitle_returns422() throws Exception {
        assertValidationError(postMovie(movieJson("a".repeat(101), 2010)));
    }

    @Test
    void postMovie_emptyTitle_returns422() throws Exception {
        assertValidationError(postMovie(movieJson("", 2010)));
    }

    @Test
    void postMovie_yearTooSmall_returns422() throws Exception {
        assertValidationError(postMovie(movieJson("Старый фильм", 1887)));
    }

    @Test
    void postMovie_yearTooBig_returns422() throws Exception {
        int tooBig = Year.now().getValue() + 2;
        assertValidationError(postMovie(movieJson("Фильм из будущего", tooBig)));
    }

    @Test
    void postMovie_wrongContentType_returns415() throws Exception {
        HttpResponse<String> resp = postMovie(movieJson("Начало", 2010), "text/plain");

        assertEquals(415, resp.statusCode(), "Ожидается 415 при неверном Content-Type");
    }

    @Test
    void postMovie_invalidJson_returns400() throws Exception {
        HttpResponse<String> resp = postMovie("{ это не json");

        assertEquals(400, resp.statusCode(), "Ожидается 400 при некорректном JSON");
        ErrorResponse error = gson.fromJson(resp.body(), ErrorResponse.class);
        assertNotNull(error.getError(), "Должно быть поле error");
    }

    @Test
    void getMovieById_existing_returns200AndMovie() throws Exception {
        HttpResponse<String> postResp = postMovie(movieJson("Начало", 2010));
        Movie created = gson.fromJson(postResp.body(), Movie.class);

        HttpResponse<String> resp = get(MoviesHandler.MOVIES_PATH_WITH_SLASH + created.getId());

        assertEquals(200, resp.statusCode(), "Ожидается 200 для существующего фильма");
        assertEquals(CT_JSON, resp.headers().firstValue("Content-Type").orElse(""));
        Movie found = gson.fromJson(resp.body(), Movie.class);
        assertEquals(created.getId(), found.getId());
        assertEquals("Начало", found.getTitle());
        assertEquals(2010, found.getYear());
    }

    @Test
    void getMovieById_notFound_returns404() throws Exception {
        HttpResponse<String> resp = get(MoviesHandler.MOVIES_PATH_WITH_SLASH + "999");

        assertEquals(404, resp.statusCode(), "Ожидается 404 для несуществующего фильма");
        ErrorResponse error = gson.fromJson(resp.body(), ErrorResponse.class);
        assertEquals("Фильм не найден", error.getError());
    }

    @Test
    void getMovieById_notNumber_returns400() throws Exception {
        HttpResponse<String> resp = get(MoviesHandler.MOVIES_PATH_WITH_SLASH + "abc");

        assertEquals(400, resp.statusCode(), "Ожидается 400, если id не число");
        ErrorResponse error = gson.fromJson(resp.body(), ErrorResponse.class);
        assertEquals("Некорректный ID", error.getError());
    }

    @Test
    void deleteMovie_existing_returns204AndRemoves() throws Exception {
        HttpResponse<String> postResp = postMovie(movieJson("Начало", 2010));
        Movie created = gson.fromJson(postResp.body(), Movie.class);

        HttpResponse<String> resp = delete(MoviesHandler.MOVIES_PATH_WITH_SLASH + created.getId());

        assertEquals(204, resp.statusCode(), "Ожидается 204 при удалении");

        HttpResponse<String> getResp = get(MoviesHandler.MOVIES_PATH_WITH_SLASH + created.getId());
        assertEquals(404, getResp.statusCode(), "После удаления фильм не должен находиться");
    }

    @Test
    void deleteMovie_notFound_returns404() throws Exception {
        HttpResponse<String> resp = delete(MoviesHandler.MOVIES_PATH_WITH_SLASH + "999");

        assertEquals(404, resp.statusCode(), "Ожидается 404 для несуществующего фильма");
        ErrorResponse error = gson.fromJson(resp.body(), ErrorResponse.class);
        assertEquals("Фильм не найден", error.getError());
    }

    @Test
    void deleteMovie_notNumber_returns400() throws Exception {
        HttpResponse<String> resp = delete(MoviesHandler.MOVIES_PATH_WITH_SLASH + "abc");

        assertEquals(400, resp.statusCode(), "Ожидается 400, если id не число");
        ErrorResponse error = gson.fromJson(resp.body(), ErrorResponse.class);
        assertEquals("Некорректный ID", error.getError());
    }

    @Test
    void getMoviesByYear_returnsOnlyMoviesOfThatYear() throws Exception {
        postMovie(movieJson("Начало", 2010));
        postMovie(movieJson("Остров проклятых", 2010));
        postMovie(movieJson("Матрица", 1999));

        HttpResponse<String> resp = get(MoviesHandler.MOVIES_PATH + "?year=2010");

        assertEquals(200, resp.statusCode());
        assertEquals(CT_JSON, resp.headers().firstValue("Content-Type").orElse(""));
        List<Movie> movies = gson.fromJson(resp.body(), new ListOfMoviesTypeToken().getType());
        assertEquals(2, movies.size(), "Должно вернуться 2 фильма 2010 года");
        for (Movie movie : movies) {
            assertEquals(2010, movie.getYear());
        }
    }

    @Test
    void getMoviesByYear_noMatches_returnsEmptyArray() throws Exception {
        postMovie(movieJson("Начало", 2010));

        HttpResponse<String> resp = get(MoviesHandler.MOVIES_PATH + "?year=2000");

        assertEquals(200, resp.statusCode());
        List<Movie> movies = gson.fromJson(resp.body(), new ListOfMoviesTypeToken().getType());
        assertTrue(movies.isEmpty(), "Ожидается пустой список");
    }

    @Test
    void getMoviesByYear_notNumber_returns400() throws Exception {
        HttpResponse<String> resp = get(MoviesHandler.MOVIES_PATH + "?year=abc");

        assertEquals(400, resp.statusCode(), "Ожидается 400, если year не число");
        ErrorResponse error = gson.fromJson(resp.body(), ErrorResponse.class);
        assertEquals("Некорректный параметр запроса — 'year'", error.getError());
    }

    @Test
    void unsupportedMethod_onMovies_returns405() throws Exception {
        HttpResponse<String> resp = send("PUT", MoviesHandler.MOVIES_PATH);

        assertEquals(405, resp.statusCode(), "Ожидается 405 для неподдерживаемого метода");
        assertEquals(CT_JSON, resp.headers().firstValue("Content-Type").orElse(""));
        ErrorResponse error = gson.fromJson(resp.body(), ErrorResponse.class);
        assertNotNull(error.getError(), "Должно быть поле error");
    }

    @Test
    void unsupportedMethod_onMovieById_returns405() throws Exception {
        HttpResponse<String> resp = send("PATCH", MoviesHandler.MOVIES_PATH_WITH_SLASH + "1");

        assertEquals(405, resp.statusCode(), "Ожидается 405 для неподдерживаемого метода");
        ErrorResponse error = gson.fromJson(resp.body(), ErrorResponse.class);
        assertNotNull(error.getError(), "Должно быть поле error");
    }
}