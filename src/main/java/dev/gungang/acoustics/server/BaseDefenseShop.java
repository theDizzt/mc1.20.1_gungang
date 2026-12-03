package dev.gungang.acoustics.server;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;

/** Only identifiers cross from client to server; prices, balances and placement come from the match. */
public final class BaseDefenseShop {
    /** {@code takenBy}: the teammate who already holds this weapon (weapons are one per team), or "". */
    /** {@code owned}: bought by this player; {@code equipped}: the one in hand (primaries are bought, then equipped). */
    public record Row(String kind,String id,String name,String description,int price,int unlock,int stock,boolean owned,boolean available,String takenBy,boolean equipped){
        public Row(String kind,String id,String name,String description,int price,int unlock,int stock,boolean owned,boolean available,String takenBy){this(kind,id,name,description,price,unlock,stock,owned,available,takenBy,owned);}
        public Row(String kind,String id,String name,String description,int price,int unlock,int stock,boolean owned,boolean available){this(kind,id,name,description,price,unlock,stock,owned,available,"");}
    }
    public record View(UUID session,boolean active,boolean open,boolean placed,long money,int wave,int seconds,boolean near,String message,int sequence,List<Row> rows,Receipt receipt,List<BotView> bots){
        public View(UUID session,boolean active,boolean open,boolean placed,long money,int wave,int seconds,boolean near,String message,int sequence,List<Row> rows,Receipt receipt){this(session,active,open,placed,money,wave,seconds,near,message,sequence,rows,receipt,List.of());}
        public View(UUID session,boolean active,boolean open,boolean placed,long money,int wave,int seconds,boolean near,String message,int sequence,List<Row> rows){this(session,active,open,placed,money,wave,seconds,near,message,sequence,rows,null);}
    }
    /** A defending bot the shop's "봇" button can give things to: its slot, name, current weapons and supply stock. */
    public record BotView(int slot,String name,String primary,String secondary,int stock,boolean alive){}
    /** Team receipt: every purchase (who, when, what), total income and spending, and the items spent on most. */
    public record Receipt(List<Entry> entries,long earned,long spent,List<Top> top){}
    /** {@code time} is mm:ss since the match began (preparation included); repeats of one purchase in a row are merged into {@code count}. */
    public record Entry(String time,String player,String item,int count,long price){}
    public record Top(String item,int count,long spent){}
    public static void request(ServerPlayer p,UUID session,int sequence,String action,String kind,String id){
        if(p==null)return;var match=MatchManager.baseDefense();
        if(match==null||!match.session().equals(session)){
            GungangNetwork.send(p,new GungangNetwork.DefenseShopView(ServerFiles.GSON.toJson(new View(session,false,false,false,0,0,0,false,"경기가 종료되었거나 변경되었습니다.",sequence,List.of()))));return;
        }
        match.shopRequest(p,sequence,action,kind,id);
    }
    private BaseDefenseShop(){}
}
