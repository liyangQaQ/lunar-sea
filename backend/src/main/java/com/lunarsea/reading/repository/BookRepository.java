package com.lunarsea.reading.repository;

import com.lunarsea.reading.entity.Book;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface BookRepository extends JpaRepository<Book, Long> {

    Optional<Book> findBySlug(String slug);
}
