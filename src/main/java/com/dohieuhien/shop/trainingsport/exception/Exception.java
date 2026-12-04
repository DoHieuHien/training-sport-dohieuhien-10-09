package com.dohieuhien.shop.trainingsport.exception;

import feign.FeignException;
import feign.RetryableException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.elasticsearch.NoSuchIndexException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestControllerAdvice
public class Exception {
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleResponseStatus(ResponseStatusException ex) {
        String message = ex.getReason() != null ? ex.getReason() : "Yêu cầu không hợp lệ";
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", message));
    }

    @ExceptionHandler(FeignException.class)
    public ResponseEntity<String> handleFeign(FeignException ex) {
        String upstream = ex.contentUTF8();
        if (ex.status() == 400 && upstream != null && !upstream.isBlank()) {
            return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_JSON).body(upstream);
        }
        HttpStatus status = ex.status() == 404 ? HttpStatus.NOT_FOUND : HttpStatus.BAD_GATEWAY;
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON)
                .body("{\"message\":\"Dịch vụ OpenLigaDB lỗi hoặc không phản hồi\"}");
    }

    @ExceptionHandler(RetryableException.class)
    public ResponseEntity<Map<String, Object>> handleDown(RetryableException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("message", "Không kết nối được OpenLigaDB (timeout hoặc mất kết nối)"));
    }

    @ExceptionHandler(NoSuchIndexException.class)
    public ResponseEntity<Map<String, Object>> handleNoIndex(NoSuchIndexException ex){
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                "message", "Chưa có dữ liệu trong Elasticsearch, hãy import leagues và matches vào ElasticSearch ở ImportData"));
    }

    @ExceptionHandler(DataAccessResourceFailureException.class)
    public ResponseEntity<Map<String, Object>> handleDown(DataAccessResourceFailureException ex){
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                "message", "Không kết nối được ElasticSearch"
        ));
    }
}
