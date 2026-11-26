package com.dohieuhien.shop.trainingsport.service.impl;

import com.dohieuhien.shop.trainingsport.document.elasticSearch.LeagueEsDocument;
import com.dohieuhien.shop.trainingsport.document.elasticSearch.MatchEsDocument;
import com.dohieuhien.shop.trainingsport.dto.respond.LeagueRow;
import com.dohieuhien.shop.trainingsport.dto.respond.MatchRow;
import com.dohieuhien.shop.trainingsport.dto.respond.PageResponse;
import com.dohieuhien.shop.trainingsport.repository.es.MatchEsRepo;
import com.dohieuhien.shop.trainingsport.service.SearchService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.elasticsearch.client.elc.NativeQuery;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.data.elasticsearch.core.SearchHitsIterator;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

import static org.springframework.util.StringUtils.hasText;


@Service
@RequiredArgsConstructor
public class SearchServiceImpl implements SearchService {

    private static final Sort LEAGUE_SORT =
            Sort.by(Sort.Order.asc("leagueShortcut"), Sort.Order.desc("leagueSeason"));

    private static final Sort MATCH_SORT =
            Sort.by(Sort.Order.asc("matchDateTimeUTC"));

    @Autowired
    private ElasticsearchOperations operations;

    @Autowired
    private MatchEsRepo matchEsRepo;

    @Override
    public PageResponse<LeagueRow> searchLeagues(String keyword, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), clamp(size),
                hasText(keyword) ? Sort.unsorted() : LEAGUE_SORT);

        SearchHits<LeagueEsDocument> hits =
                operations.search(leagueQuery(keyword, pageable), LeagueEsDocument.class);

        List<LeagueRow> rows = hits.getSearchHits().stream()
                .map(h ->  toLeagueRow(h.getContent(), true)).toList();
        return toPage(rows, hits.getTotalHits(), pageable);
    }

    @Override
    public PageResponse<MatchRow> searchMatches(String leagueShortcut, String leagueSeason, String keyword, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), clamp(size),
                hasText(keyword) ? Sort.unsorted() : MATCH_SORT);

        SearchHits<MatchEsDocument> hits = operations.search(
                matchQuery(leagueShortcut, leagueSeason, keyword, pageable), MatchEsDocument.class);

        List<MatchRow> rows = hits.getSearchHits().stream()
                .map(h ->  toMatchRow(h.getContent())).toList();
        return toPage(rows, hits.getTotalHits(), pageable);
    }

    //============
    @Override
    public List<LeagueRow> exportLeagues(String keyword) {
        Pageable pageable = PageRequest.of(0, 1000, hasText(keyword) ? Sort.unsorted() : LEAGUE_SORT);
        return scroll(leagueQuery(keyword, pageable), LeagueEsDocument.class).stream()
                .map(d -> toLeagueRow(d, false))
                .toList();
    }

    @Override
    public List<MatchRow> exportMatches(String leagueShortcut, String leaguesSeason, String keyword) {
        Pageable pageable = PageRequest.of(0, 1000, hasText(keyword) ? Sort.unsorted() : MATCH_SORT);
        return scroll(matchQuery(leagueShortcut, leaguesSeason, keyword, pageable), MatchEsDocument.class)
                .stream().map(this::toMatchRow).toList();
    }
    //============
    private NativeQuery leagueQuery(String keyword, Pageable pageable) {
        return NativeQuery.builder()
                .withQuery(q -> hasText(keyword)
                        ? q.multiMatch(m -> m.query(keyword)
                                            .fields("leagueName", "sportName")
                                            .fuzziness("AUTO"))
                        : q.matchAll(m -> m))
                .withPageable(pageable)
                .withTrackTotalHits(true)
                .build();
    }

    private NativeQuery matchQuery(String leagueShortcut, String leagueSeason, String keyword, Pageable pageable) {
        final boolean hasShortcut = hasText(leagueShortcut);
        final boolean hasSeason = hasText(leagueSeason);
        if (hasShortcut != hasSeason) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Phải truyền cả leagueShortcut và leagueSeason, hoặc không truyền cái nào");
        }

        return NativeQuery.builder()
                .withQuery(q -> q.bool(b -> {
                    if (hasText(keyword)) {
                        b.must(m -> m.multiMatch(mm -> mm.query(keyword)
                                .fields("team1Name", "team2Name", "leagueName", "groupName")
                                .fuzziness("AUTO")));
                    } else {
                        b.must(m -> m.matchAll(ma -> ma));
                    }
                    if (hasShortcut) {
                        b.filter(f -> f.term(t -> t.field("leagueShortcut").value(leagueShortcut)));
                        b.filter(f -> f.term(t -> t.field("leagueSeason").value(leagueSeason)));
                    }
                    return b;
                }))
                .withPageable(pageable)
                .withTrackTotalHits(true)
                .build();
    }

    //=============
    private LeagueRow toLeagueRow(LeagueEsDocument content, boolean b) {
        boolean hasMatches = b
                && matchEsRepo.existsByLeagueShortcutAndLeagueSeason(content.getLeagueShortcut(), content.getLeagueSeason());
        return new LeagueRow(content.getLeagueId(), content.getLeagueName(), content.getLeagueShortcut(), content.getLeagueSeason(), content.getSportName(), hasMatches, content.getLastImportedAt());
    }
    private MatchRow toMatchRow(MatchEsDocument content) {
        return new MatchRow(content.getMatchId(), content.getLeagueShortcut(), content.getLeagueSeason(), content.getMatchDateTime(), content.getGroupName(), content.getTeam1Name(), content.getTeam2Name(), content.getScore(), content.getFinished());
    }

    private <T> PageResponse<T> toPage(List<T> rows, long totalHits, Pageable pageable) {
        int totalPages = (int) Math.ceil((double) totalHits / pageable.getPageSize());
        return new PageResponse<>(rows, totalHits, totalPages, pageable.getPageNumber(), pageable.getPageSize());
    }

    private <T> List<T> scroll(NativeQuery nativeQuery, Class<T> type) {
        List<T> result = new ArrayList<>();
        try (SearchHitsIterator<T> it = operations.searchForStream(nativeQuery, type)) {
            while (it.hasNext()) {
                result.add(it.next().getContent());
            }
        }
        return result;
    }

    private int clamp(int size) {
        return Math.min(Math.max(size, 1), 100);
    }
}
