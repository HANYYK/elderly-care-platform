import com.yilin.elderlycare.module.order.service.StaffMetrics.Stats;
import java.util.*;
import java.math.BigDecimal;
import java.nio.file.*;

class DispatchStudy {
    record Person(int skills, int rated, int rating, int punctual, int accepted, int known) {}
    static String run(String scene,int seed,int mode) {
        Random rng = new Random(91200L + seed), tie = new Random(seed);
        int n = scene.equals("scarce") ? 8 : 20;
        Person[] staff = new Person[n];
        for (int i=0;i<n;i++) {
            int count=scene.equals("newcomers") && i%2==0 ? 0:20;
            staff[i]=new Person(1+rng.nextInt(15),count,3+rng.nextInt(3),count==0?0:13+rng.nextInt(8),
                count==0?0:12+rng.nextInt(9),rng.nextInt(6));
        }
        int[] load=new int[n],jobs=new int[n],total=new int[n];
        int assigned=0, familiar=0, minutes=0, score=0;
        int batch=scene.equals("peak")?80:40;
        for(int j=0;j<1000;j++){
            if(j%batch==0){Arrays.fill(load,0);Arrays.fill(jobs,0);}
            int skill=1<<rng.nextInt(4),duration=30*(1+rng.nextInt(4)),elder=rng.nextInt(n);
            int best=-1; double max=-1;
            int[] ranks=Arrays.stream(jobs).distinct().sorted().toArray();
            for(int i=0;i<n;i++){
                Person p=staff[i];
                if((p.skills & skill)==0 || load[i]+duration>240 || jobs[i]>=4)continue;
                int rank=Arrays.binarySearch(ranks,jobs[i]);
                double merit=switch(mode){
                    case 0 -> tie.nextDouble();
                    case 1 -> p.rated==0?4:p.rating;
                    case 2 -> 240-load[i];
                    case 3 -> 85+2*(p.rated==0?5:p.rating)+(rank==0?5:rank==1?3:1);
                    default -> {
                        var parts=new Stats(240,load[i],load[i],i==elder?p.known:0,p.rated,p.rating*p.rated,
                            p.rated,p.punctual,p.accepted,p.rated).scores(1-jobs[i]/4.0,1-load[i]/240.0);
                        double all=parts.values().stream().mapToDouble(BigDecimal::doubleValue).sum();
                        double continuity=parts.get("服务熟悉").doubleValue();
                        double weight=switch(mode){case 5->0;case 6->5;case 7->15;default->10;};
                        yield (all-continuity)*(100-weight)/90+continuity*weight/10;
                    }
                };
                if(merit>max){best=i;max=merit;}
            }
            if(best<0) continue;
            assigned++; load[best]+=duration; minutes+=duration; jobs[best]++; total[best]++;
            if(best==elder && staff[best].known>0) familiar++;
            score+=staff[best].rated==0?4:staff[best].rating;
        }
        double sd=Math.sqrt(Arrays.stream(total).mapToDouble(v->Math.pow(v-Arrays.stream(total).average().orElse(0),2)).average().orElse(0));
        return String.format(Locale.ROOT,"%s,%d,%s,%.5f,%.5f,%.5f,%.5f,%.5f",scene,seed,
            List.of("random","rating","idle","legacy","v2","without_history","history_5","history_15").get(mode),
            assigned/1000.0,familiar/(double)assigned,score/(double)assigned,sd,minutes/(Math.ceil(1000.0/batch)*240*n));
    }
    public static void main(String[] args)throws Exception{
        var lines=new ArrayList<String>();
        lines.add("scenario,seed,strategy,assigned_rate,continuity,mean_rating,load_sd,utilization");
        for(String scene:List.of("regular","scarce","peak","newcomers"))
            for(int seed=0;seed<30;seed++)for(int mode=0;mode<8;mode++)lines.add(run(scene,seed,mode));
        Files.write(Path.of(args[0]),lines);
    }
}
