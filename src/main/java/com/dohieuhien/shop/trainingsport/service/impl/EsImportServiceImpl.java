package com.dohieuhien.shop.trainingsport.service.impl;

import com.dohieuhien.shop.trainingsport.document.League;
import com.dohieuhien.shop.trainingsport.document.Match;
import com.dohieuhien.shop.trainingsport.document.elasticSearch.LeagueEsDocument;
import com.dohieuhien.shop.trainingsport.document.elasticSearch.MatchEsDocument;
import com.dohieuhien.shop.trainingsport.dto.MatchApi;
import com.dohieuhien.shop.trainingsport.dto.respond.ImportResult;
import com.dohieuhien.shop.trainingsport.repository.LeagueRepo;
import com.dohieuhien.shop.trainingsport.repository.MatchRepo;
import com.dohieuhien.shop.trainingsport.repository.es.LeagueEsRepo;
import com.dohieuhien.shop.trainingsport.repository.es.MatchEsRepo;
import com.dohieuhien.shop.trainingsport.service.EsImportService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.IndexOperations;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;


@Service
@RequiredArgsConstructor
public class EsImportServiceImpl implements EsImportService {

    @Autowired
    private LeagueRepo leagueRepo;

    @Autowired
    private MatchRepo matchRepo;

    @Autowired
    private LeagueEsRepo leagueEsRepo;

    @Autowired
    private MatchEsRepo matchEsRepo;

    @Autowired
    private ElasticsearchOperations operations;

    @Override
    public ImportResult importLeagueToElasticSearch() {
        if(leagueRepo.count() == 0){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chưa có dữ liệu leagues trong MongoDB, hãy Import Leagues trước");
        }
        ensureIndex(LeagueEsDocument.class);

        int fetched  = 0, inserted = 0, updated =0;
        Pageable pageable = PageRequest.of(0, 500, Sort.by("leagueId"));
        Page<League> page;
        do{
            page = leagueRepo.findAll(pageable);
            List<LeagueEsDocument> docs = page.getContent().stream().map(this::toEs).toList();

            int existing = count(leagueEsRepo.findAllById(
                    docs.stream().map(LeagueEsDocument::getLeagueId).toList()));
            leagueEsRepo.saveAll(docs);

            fetched += docs.size();
            updated += existing;
            inserted += docs.size() - existing;
            pageable = pageable.next();
        } while (page.hasNext());

        operations.indexOps(LeagueEsDocument.class).refresh();
        return new ImportResult("elasticsearch-leagues", fetched, inserted, updated);
    }

    @Override
    public ImportResult importMatchesToElasticSearch() {
        if(matchRepo.count() == 0){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chưa có dữ liệu matches trong MongoDB, hãy Import Matches trước");
        }
        ensureIndex(MatchEsDocument.class);

        int fetched  = 0, inserted = 0, updated =0;
        Pageable pageable = PageRequest.of(0, 500, Sort.by("matchId"));
        Page<Match> page;
        do{
            page = matchRepo.findAll(pageable);
            List<MatchEsDocument> docs = page.getContent().stream().map(this::toEs).toList();

            int existing = count(matchEsRepo.findAllById(
                    docs.stream().map(MatchEsDocument::getMatchId).toList()));
            matchEsRepo.saveAll(docs);

            fetched += docs.size();
            updated += existing;
            inserted += docs.size() - existing;
            pageable = pageable.next();
        } while (page.hasNext());

        operations.indexOps(MatchEsDocument.class).refresh();
        return new ImportResult("elasticsearch-leagues", fetched, inserted, updated);
    }
    private LeagueEsDocument toEs(League league) {
        return LeagueEsDocument.builder()
                .leagueId(league.getLeagueId())
                .leagueName(league.getLeagueName())
                .leagueShortcut(league.getLeagueShortcut())
                .leagueSeason(league.getLeagueSeason())
                .sportName(league.getSportName())
                .lastImportedAt(league.getLastImportedAt() != null ? league.getLastImportedAt().toString() : null )
                .build();
    }
    private MatchEsDocument toEs(Match match) {
        return MatchEsDocument.builder().matchId(match.getMatchId())
                .leagueShortcut(match.getLeagueShortcut())
                .leagueSeason(match.getLeagueSeason())
                .leagueName(match.getLeagueName())
                .matchDateTime(match.getMatchDateTime())
                .matchDataTimeUTC(match.getMatchDateTimeUTC())
                .groupName(match.getGroup() != null ? match.getGroup().groupName() : null)
                .team1Name(match.getTeam1() != null ? match.getTeam1().teamName() : null)
                .team2Name(match.getTeam2() != null ? match.getTeam2().teamName() : null)
                .score(finalScore(match))
                .finished(match.getMatchIsFinished())
                .lastImportedAt(match.getLastImportedAt() != null ? match.getLastImportedAt().toString() : null)
                .build();
    }

    private String finalScore(Match match) {
        if(match.getMatchResults() == null || match.getMatchResults().isEmpty()) return null;
        MatchApi.Result r = match.getMatchResults().stream()
                .filter(x -> Objects.equals(x.resultTypeID(), 2)).findFirst().orElseGet(() -> match.getMatchResults().stream().max(Comparator.comparing(x -> x.resultOrderID() == null ? 0 : x.resultOrderID())).orElse(null));
        return r == null ? null : r.pointsTeam1() + " : " + r.pointsTeam2();
    }

    private int count(Iterable<?> items) {
        int n =0;
        for (Object ignored : items) n++;
        return n;
    }

    private void ensureIndex(Class<?> type) {
        IndexOperations ops = operations.indexOps(type);
        if(!ops.exists()) ops.createWithMapping();
    }


}
