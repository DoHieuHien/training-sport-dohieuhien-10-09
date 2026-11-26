package com.dohieuhien.shop.trainingsport.service;

import com.dohieuhien.shop.trainingsport.document.League;
import com.dohieuhien.shop.trainingsport.dto.respond.LeagueRow;
import com.dohieuhien.shop.trainingsport.dto.respond.MatchRow;
import com.dohieuhien.shop.trainingsport.dto.respond.PageResponse;

import java.util.List;

public interface SearchService {
    PageResponse<LeagueRow> searchLeagues(String keyword, int page, int size);

    PageResponse<MatchRow> searchMatches(String leagueShortcut, String leagueSeason, String keyword, int page, int size);

    List<LeagueRow> exportLeagues(String keyword);

    List<MatchRow> exportMatches(String leagueShortcut, String leaguesSeason, String keyword);
}
