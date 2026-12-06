package ru.fitnessclub.domain;

import java.util.List;

/** Страница списка: серверная пагинация (page начинается с 1). */
public record Page<T>(List<T> items, long total, int page, int limit) { }
