package com.finsight.dsa;

import com.finsight.dsa.SearchEngine.Page;
import com.finsight.processing.DocumentProcessor.PageText;
import com.finsight.service.Db;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class Library {

  final Db db;
  final Engine engine;

  public Library(Db db, Engine engine) {
    this.db = db;
    this.engine = engine;
  }

  public void load() {
    for (long id : db.queryForList(
      "select distinct version_id from postings",
      Long.class
    ))
      refresh(id);
  }

  record Entry(Page p, String text, Map<String, List<Integer>> positions) {}

  public synchronized void refresh(long... versions) {
    List<Entry> entries = new ArrayList<>();
    for (long id : versions) {
      var temp = new HashMap<Integer, Entry>();
      db.query(
        "select p.page_no,p.text,r.* from document_pages p join report_list r on p.version_id=r.id where r.id=? and file_missing=false and r.status in ('INDEXED','SUPERSEDED','NEEDS_REVIEW')",
        (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
          int n = rs.getInt("page_no");
          var page = new Page(
            rs.getLong("document_id"),
            id,
            n,
            rs.getBoolean("is_active"),
            rs.getString("symbol"),
            rs.getString("fiscal_year"),
            rs.getString("quarter"),
            rs.getString("report_type")
          );
          temp.put(n, new Entry(page, rs.getString("text"), new HashMap<>()));
        },
        id
      );
      db.query(
        "select p.page_no,t.term,p.positions from postings p join terms t on t.id=p.term_id where version_id=?",
        (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
          var entry = temp.get(rs.getInt(1));
          if (entry != null) entry.positions.put(
            rs.getString(2),
            Arrays.stream(rs.getString(3).split(","))
              .map(Integer::valueOf)
              .toList()
          );
        },
        id
      );
      entries.addAll(temp.values());
    }
    engine.write(() -> {
      for (long id : versions) engine.removeDocument(id);
      for (var e : entries) engine.indexDocument(e.p, e.text, e.positions);
    });
  }

  public void persist(
    long version,
    List<PageText> pages,
    List<Map<String, List<Integer>>> data
  ) {
    db.update("delete from postings where version_id=?", version);
    var terms = new TreeSet<String>();
    data.forEach(m -> terms.addAll(m.keySet()));
    db.batchUpdate(
      "insert into terms(term) values(?) on duplicate key update id=id",
      terms,
      500,
      (ps, s) -> ps.setString(1, s)
    );
    var ids = new HashMap<String, Long>();
    db.query(
      "select term,id from terms",
      (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
        ids.put(rs.getString(1), rs.getLong(2));
      }
    );
    List<Object[]> rows = new ArrayList<>();
    for (int i = 0; i < pages.size(); i++) {
      var p = pages.get(i);
      for (var pair : data.get(i).entrySet()) {
        var pos = pair.getValue();
        rows.add(new Object[] {
          ids.get(pair.getKey()),
          version,
          p.number(),
          pos.size(),
          String.join(",", pos.stream().map(Object::toString).toList()),
        });
      }
    }
    db.batchUpdate(
      "insert into postings(term_id,version_id,page_no,tf,positions) values(?,?,?,?,?)",
      rows
    );
    updateCounts();
  }

  public void updateCounts() {
    db.update(
      "update terms t left join (select term_id,count(*) n from postings p join document_versions v on p.version_id=v.id where v.is_active=1 and v.file_missing=0 group by term_id) a on a.term_id=t.id set t.df=coalesce(a.n,0)"
    );
    db.update(
      "update system_settings set setting_value=setting_value+1 where setting_key='index_version'"
    );
  }
}
