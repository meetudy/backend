package com.example.demo.subway.entity;

import jakarta.persistence.*;

@Entity //이 클래스는 테이블 한 행이다
@Table(name="station_edges") //테이블 이름 (클래스명과 다를 때만)
public class StationEdge {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY) //DB가 만들어주기 때문
    private Long id; //BIGINT (SQL) -> Long (java)

    private Integer fromNodeId;
    private Integer toNodeId;
    private Integer seconds;
    private String edgeType;
    private String source;

    protected StationEdge(){
    }

    public String getSource() {
        return source;
    }

    public String getEdgeType() {
        return edgeType;
    }

    public Integer getSeconds() {
        return seconds;
    }

    public Integer getToNodeId() {
        return toNodeId;
    }

    public Integer getFromNodeId() {
        return fromNodeId;
    }

    public Long getId() {
        return id;
    }
}
