package dev.gungang.acoustics.server;

import java.util.List;

public record MatchSnapshot(boolean active, boolean result, String map, String phase, int seconds, boolean countdown,
                            String winner, int alphaScore, int bravoScore, List<Row> players,
                            Capture point, TeamOptions options, List<Respawn> respawns,int elapsedSeconds,String weather,String dimension,BombMatch.View bomb,String timeOfDay,EscortMatch.View escort,
                            BaseDefenseMatch.View defense) {
    public MatchSnapshot(boolean active,boolean result,String map,String phase,int seconds,boolean countdown,String winner,
                         int alphaScore,int bravoScore,List<Row> players,Capture point,TeamOptions options,List<Respawn> respawns,int elapsedSeconds,String weather,String dimension,BombMatch.View bomb,String timeOfDay,EscortMatch.View escort){
        this(active,result,map,phase,seconds,countdown,winner,alphaScore,bravoScore,players,point,options,respawns,elapsedSeconds,weather,dimension,bomb,timeOfDay,escort,null);
    }
    public MatchSnapshot(boolean active,boolean result,String map,String phase,int seconds,boolean countdown,String winner,
                         int alphaScore,int bravoScore,List<Row> players,Capture point,TeamOptions options,List<Respawn> respawns,int elapsedSeconds,String weather,String dimension,BombMatch.View bomb,String timeOfDay){
        this(active,result,map,phase,seconds,countdown,winner,alphaScore,bravoScore,players,point,options,respawns,elapsedSeconds,weather,dimension,bomb,timeOfDay,null);
    }
    public MatchSnapshot(boolean active,boolean result,String map,String phase,int seconds,boolean countdown,String winner,
                         int alphaScore,int bravoScore,List<Row> players,Capture point,TeamOptions options,List<Respawn> respawns,int elapsedSeconds,String weather,String dimension,BombMatch.View bomb){
        this(active,result,map,phase,seconds,countdown,winner,alphaScore,bravoScore,players,point,options,respawns,elapsedSeconds,weather,dimension,bomb,"day");
    }
    public MatchSnapshot(boolean active,boolean result,String map,String phase,int seconds,boolean countdown,String winner,
                         int alphaScore,int bravoScore,List<Row> players,Capture point,TeamOptions options,List<Respawn> respawns,int elapsedSeconds,String weather,String dimension){
        this(active,result,map,phase,seconds,countdown,winner,alphaScore,bravoScore,players,point,options,respawns,elapsedSeconds,weather,dimension,null);
    }
    public MatchSnapshot(boolean active,boolean result,String map,String phase,int seconds,boolean countdown,String winner,
                         int alphaScore,int bravoScore,List<Row> players,Capture point,TeamOptions options,List<Respawn> respawns) {
        this(active,result,map,phase,seconds,countdown,winner,alphaScore,bravoScore,players,point,options,respawns,result?seconds:0,"clear","");
    }
    public MatchSnapshot withBomb(BombMatch.View value){return new MatchSnapshot(active,result,map,phase,seconds,countdown,winner,alphaScore,bravoScore,players,point,options,respawns,elapsedSeconds,weather,dimension,value,timeOfDay,escort,defense);}
    public record Capture(String name, float progress, boolean contested, int owner, int goal, String mode, int completed) {
        public Capture(String name,float progress,boolean contested,int owner,int goal) { this(name,progress,contested,owner,goal,"CONTROL",0); }
    }
    public record Respawn(String id, int remainingTicks, int totalTicks) { }
    public MatchSnapshot(boolean active, boolean result, String map, String phase, int seconds, boolean countdown,
                         String winner, int alphaScore, int bravoScore, List<Row> players) {
        this(active,result,map,phase,seconds,countdown,winner,alphaScore,bravoScore,players,null,TeamOptions.defaults(),List.of());
    }
    public record Row(String id, String name, String team, int kills, int deaths, int assists, double damage, int playSeconds,
                      int score,int color,int protectionTicks,int protectionTotal,String skin) {
        /** The same row with no kills or deaths: 기지방어 adds neither to career records. */
        public Row withoutKillsDeaths(){return new Row(id,name,team,0,0,assists,damage,playSeconds,score,color,protectionTicks,protectionTotal,skin);}
        public Row(String id,String name,String team,int kills,int deaths,int assists,double damage,int playSeconds,int score,int color,int protectionTicks,int protectionTotal){
            this(id,name,team,kills,deaths,assists,damage,playSeconds,score,color,protectionTicks,protectionTotal,"");
        }
        public Row(String id,String name,String team,int kills,int deaths,int assists,double damage,int playSeconds){this(id,name,team,kills,deaths,assists,damage,playSeconds,kills,0,0,0);}
    }
}
