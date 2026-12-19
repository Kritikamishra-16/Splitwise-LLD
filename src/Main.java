import java.lang.reflect.Array;
import java.util.*;


enum SplitType{
    EQUAL,
    EXACT,
    PERCENTAGE
}

interface Observer{
    void update(String msg);
}

class User implements Observer{
    public static int nextUserId =0;
    String userId;
    String name;
    String email;
    HashMap<String, Double> balances;  //1-1 splits

    public User(String name, String email) {
        this.userId = "user"+(++nextUserId);
        this.name = name;
        this.email = email;
        this.balances = new HashMap<>(); // positive+ -> aapko paisa milega, negative- -> aapko paisa dena hoga
    }

    @Override
    public void update(String msg) {
        System.out.println("Notification sent to "+name+ ":" +msg);
    }

    void updateBalance(String otherUserId, Double amount){
        balances.put(otherUserId, balances.getOrDefault(otherUserId, 0.0)+amount);
        if (Math.abs(balances.get(otherUserId))<0.01){
            balances.remove(otherUserId);
        }
    }

    //Negative -> jo paise aapko dena hoga
    double getTotalOwed(){
        double amt =0;
        for (var e: balances.entrySet()){
            if (e.getValue()<0){
                amt+=e.getValue();
            }
        }
        return amt;
    }

    //Positive -> jo paise aapko milenge
    double getTotalOwing(){
        double amt =0;
        for (var e: balances.entrySet()){
            if (e.getValue()>0){
                amt+=e.getValue();
            }
        }
        return amt;
    }
}

class Split{
    String userId;
    Double amount;

    public Split(String userId, Double amount) {
        this.userId = userId;
        this.amount = amount;
    }
}


interface SplitStrategy{
    List<Split> calculateSplit(Double amount,
                               List<String> users,
                               List<Double> values);
}

class ExactSplitStrategy implements SplitStrategy{

    List<Split> splits = new ArrayList<>();
    @Override
    public List<Split> calculateSplit(Double amount, List<String> users, List<Double> values) {
        for (int i=0;i<users.size();i++){
            splits.add(new Split(users.get(i), values.get(i)));
        }
        return splits;
    }
}

class EqualSplitStrategy implements SplitStrategy{

    List<Split> splits = new ArrayList<>();
    @Override
    public List<Split> calculateSplit(Double amount, List<String> users, List<Double> values) {
        Double equalAmt = amount/users.size();
        for (String userId: users){
            splits.add(new Split(userId, equalAmt));
        }
        return splits;
    }
}

class PercentageSplitStrategy implements SplitStrategy{

    List<Split> splits;
    @Override
    public List<Split> calculateSplit(Double amount, List<String> users, List<Double> values) {
        //in this values will have %age
        for (int i=0;i<users.size();i++){
            Double amt = amount * (values.get(i)/100.0);
            splits.add(new Split(users.get(i), amt));
        }
        return splits;
    }
}


class SplitFactory{
    public static SplitStrategy getSplitStrategy(SplitType type){
        if (type.equals(SplitType.EQUAL))
            return  new EqualSplitStrategy();
        else if(type.equals(SplitType.EXACT))
            return  new ExactSplitStrategy();
        else
            return new PercentageSplitStrategy();
    }
}


class Expense{
    public static int nextExpenseId =0;
    String expenseId;
    String description;
    Double amount;
    String paidUserId;
    String groupId;

    //List of splits -> kiska kitna share hai is expense me
    // userId -> amount
    List<Split> splits;

    public Expense(String description, Double amount, String paidUserId, String groupId, List<Split> splits) {
        this.expenseId = "expense"+(++nextExpenseId);
        this.description = description;
        this.amount = amount;
        this.paidUserId = paidUserId;
        this.groupId = groupId;
        this.splits = splits;
    }
}


class Group{
    public static int nextGroupId =0;
    String groupId;
    String name;
    List<User> users; //all (users) observer's list
    HashMap<String, Expense> groupExpenses; // All expenses in group -> { expenseId -> expense }
    HashMap<String, HashMap<String, Double>> groupBalances; // userId -> { otherUserId -> balance }

    public Group(String name) {
        this.groupId = "group"+ (++nextGroupId);
        this.name = name;
        users = new ArrayList<>();
        groupExpenses = new HashMap<>();
        groupBalances = new HashMap<>();
    }

    // Observable methods -> add / remove / notify

    void addUser(User user){
        users.add(user);

        //Initialize group balance for user
        groupBalances.put(user.userId, new HashMap<>());
        System.out.println("User "+ user.name + " added in the group "+ name);
    }

    boolean removeUser(String userId){
        if (!canUserLeaveGroup(userId)){
            System.out.println("User have balances to settle");
            return false;
        }

        //remove from users
        users.removeIf(user -> user.userId.equals(userId));

        //remove user personal balance
        groupBalances.remove(userId);

        //remove user from other user's balances
        for (var e: groupBalances.entrySet()){
            e.getValue().remove(userId);
        }
        return true;
    }

    void notify(String msg){
        for (Observer user: users){
            user.update(msg);
        }
    }

    boolean canUserLeaveGroup(String userId){
        if (!isMember(userId)){
            throw new IllegalArgumentException("User is not part of the group");
        }
        //user can only leave the group if its balance sheet is clear
        HashMap<String, Double> userBalanceSheet = groupBalances.get(userId);
        for (var e: userBalanceSheet.entrySet()){
            if (Math.abs(e.getValue())>0.1)
                return false; //has outstanding balance
        }
        return true;
    }

    boolean isMember(String userId){
        return groupBalances.containsKey(userId);
    }


    // Main methods -> addExpense / updateBalance / settleExpense
    void updateBalance(String fromUserId, String toUserId, double amount){
        groupBalances.get(fromUserId).put(toUserId,
                groupBalances.get(fromUserId).getOrDefault(toUserId, 0.0)+amount);

        groupBalances.get(toUserId).put(fromUserId,
                groupBalances.get(toUserId).getOrDefault(fromUserId,0.0)-amount);

        //Remove if balance becomes zero
        if (Math.abs(groupBalances.get(fromUserId).get(toUserId)) < 0.1){
            groupBalances.get(fromUserId).remove(toUserId);
        }

        if (Math.abs(groupBalances.get(toUserId).get(fromUserId)) < 0.01){
            groupBalances.get(toUserId).remove(fromUserId);
        }
    }

    //Add expense to this group
    boolean addExpense(String description, double amount, List<String> involvedUsers,
                    List<Double> splitValues, SplitType splitType, String paidUserId){
        // validate if paidUser and involvedUsers are part of the group
        if (!isMember(paidUserId)){
            throw new IllegalArgumentException("User is not part of the group");
        }

        for (String userId: involvedUsers){
            if (!isMember(userId))
                throw new IllegalArgumentException("involvedUsers are not a part of this group");
        }

        //Generate splits using strategy  & factory pattern
        List<Split> splits = SplitFactory.getSplitStrategy(splitType).calculateSplit(
                amount, involvedUsers, splitValues
        );

        //create expense and add in groupExpenses
        Expense expense = new Expense(description, amount, paidUserId, groupId, splits);
        groupExpenses.put(expense.expenseId, expense);

        //Update user balances
        for (Split split: splits){
            if (!split.userId.equals(paidUserId)){
                updateBalance(paidUserId, split.userId, split.amount);
            }
        }

        //Send Notifications
        notify("New expense added: "+ description + " amount:"+ amount);
        return true;

    }

    User getUserByUserId(String userId){
        User user = null;
        for (User member: users){
            if (member.userId.equals(userId)){
                user = member;
            }
        }
        return user;
    }

    boolean settleExpense(String fromUserId, String toUserId, Double amount) {
        if (!isMember(fromUserId) || !isMember(toUserId)) {
            throw new IllegalArgumentException("User not part of the group");
        }

        //update user balance
        updateBalance(fromUserId, toUserId, amount);

        //send notification
        notify("Settlement: " + getUserByUserId(fromUserId).name + " paid " + getUserByUserId(toUserId).name + " Rs:" + amount);
        return true;
    }

    //Get user's group balance
    public HashMap<String, Double> getUserGroupBalance(String userId){
        HashMap<String, Double> balance = groupBalances.get(userId);
        System.out.println(getUserByUserId(userId).name);
        for (var e: balance.entrySet()){
            System.out.println(getUserByUserId(e.getKey()).name+ "->" + e.getValue());
        }
        return balance;
    }

    void simplifyGroupDebts(){
        groupBalances = DebtSimplifier.simplifyDebts(groupBalances);
    }

}


class DebtSimplifier {

    static class Balance{
        String userId;
        double amount;

        public Balance(String userId, double amount) {
            this.userId = userId;
            this.amount = amount;
        }
    }

    public static HashMap<String, HashMap<String, Double>> simplifyDebts(HashMap<String, HashMap<String, Double>> groupBalances){
        HashMap<String, HashMap<String, Double>> simplified = new HashMap<>();

        //maxheap -> positive wale -> inko paise lene hai
        PriorityQueue<Balance> creditors = new PriorityQueue<>(
                (a, b) -> Double.compare(b.amount, a.amount)
        );

        //maxheap -> negative wale -> inko paise debe hai
        PriorityQueue<Balance> debtors = new PriorityQueue<>(
                (a, b) ->Double.compare(b.amount, a.amount)
        );

        /*
        1. Calculate each user total amount ( +/-)
        2. Divide into PQ of debtors or creditors
        3. pop from pq and put in simplified user's balance map -> if not zero push left amount back in pq -> keep doing thing until both pqs are empty
         */

        for (String userId: groupBalances.keySet()){
            double totalAmt =0;
            for (Double amt: groupBalances.get(userId).values()){
                totalAmt+=amt;
            }

            if (totalAmt>0)
                creditors.offer(new Balance(userId, totalAmt));
            else if (totalAmt<0)
                debtors.offer(new Balance(userId, -totalAmt)); //-totalAmt = -(-500) = 500;

            simplified.put(userId, new HashMap<>());

        }

        while(!creditors.isEmpty() && !debtors.isEmpty()){
            Balance creditor = creditors.poll();
            Balance debtor = debtors.poll();

            double amt = Math.min(creditor.amount, debtor.amount);
            simplified.get(creditor.userId).put(debtor.userId, amt);
            simplified.get(debtor.userId).put(creditor.userId, -amt);

            creditor.amount-=amt;
            debtor.amount-=amt;

            if (creditor.amount>0.1){
                creditors.offer(creditor);
            }
            if (debtor.amount>0.1){
                debtors.offer(debtor);
            }
        }

        return simplified;
    }
}

class IndividualExpenseService{
    Map<String, Expense> expenses = new HashMap<>();

    void addIndividualExpense(String description, double amount, User paidUser, User toUser, SplitType splitType,
                              List<Double> values){
        List<Split> splits = SplitFactory.getSplitStrategy(splitType).calculateSplit(
                amount, Arrays.asList(paidUser.userId, toUser.userId), values
        );

        //create expense
        Expense expense = new Expense(description, amount, paidUser.userId, null, splits);
        expenses.put(expense.expenseId, expense);

        //update user balance
        for (Split split: splits){
            if (!split.userId.equals(paidUser.userId)){
                paidUser.updateBalance(toUser.userId, split.amount);
                toUser.updateBalance(paidUser.userId, -split.amount);
            }
        }

    }

    void settleIndividualExpense(User fromUser, User toUser, double amount){
        fromUser.updateBalance(toUser.userId, amount);
        toUser.updateBalance(fromUser.userId, -amount);
    }
}


public class Main{
    public static void main(String []args){
        //create User
        User kritika = new User("Kritika", "kritmishra@microsoft.com");
        User adarsh = new User("Adarsh", "adarshrai@ixigo.com");
        User nidhi = new User("Nidhi", "nidhi@google.com");

        //create group
        Group hostelGroup = new Group("HostelGroup");

        hostelGroup.addUser(kritika);
        hostelGroup.addUser(adarsh);
        hostelGroup.addUser(nidhi);

        //kritika paid 800 for lunch
        hostelGroup.addExpense("Lunch", 800, Arrays.asList(kritika.userId,
                adarsh.userId, nidhi.userId), new ArrayList<>(), SplitType.EQUAL, kritika.userId);


        //adarsh paid 600 for party
        hostelGroup.addExpense("Party", 600, Arrays.asList(kritika.userId,
                adarsh.userId, nidhi.userId), Arrays.asList(200.0, 200.0, 200.0), SplitType.EXACT, adarsh.userId);


        hostelGroup.getUserGroupBalance(kritika.userId);
        hostelGroup.settleExpense(nidhi.userId, kritika.userId, 266.6666666666667);
        hostelGroup.getUserGroupBalance(kritika.userId);
    }
}