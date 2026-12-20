package com.raidpurpletimeline;

public final class PurpleProbabilityCalculator
{
	public static final class ChanceResult
	{
		public final double teamProb;
		public final double personalProb;

		public ChanceResult(double teamProb, double personalProb)
		{
			this.teamProb = clamp01(teamProb);
			this.personalProb = clamp01(personalProb);
		}
	}

	private static final double COX_POINTS_FOR_100_PCT = 867_600.0;
	private static final int COX_MAX_POINTS_PER_ROLL = 570_000;
	private static final int COX_MAX_ROLLS = 6;
	private static final int COX_DEFAULT_PERSONAL_PTS = 30_000;

	private static final int TFA_MAX_TEAM_POINTS = 700;

	private PurpleProbabilityCalculator()
	{
	}

	private static double clamp01(double v)
	{
		if (Double.isNaN(v) || Double.isInfinite(v))
		{
			return 0.0;
		}
		return Math.max(0.0, Math.min(1.0, v));
	}

	/**
	 * Chambers of Xeric (Regular & CM): 8,676 points = 1%, capped at 570,000 points (65.70%) per roll up to 6 rolls.
	 */
	public static ChanceResult computeCox(int totalPoints, int personalPoints, int teamSize)
	{
		int n = Math.max(1, teamSize);
		if (totalPoints <= 0)
		{
			int estPersonal = personalPoints > 0 ? personalPoints : COX_DEFAULT_PERSONAL_PTS;
			int estTotal = (int) Math.min(Integer.MAX_VALUE, (long) estPersonal * n);
			return computeCoxFromPoints(estTotal, estPersonal);
		}
		int effPersonal = personalPoints >= 0 ? Math.min(totalPoints, personalPoints) : Math.round(totalPoints / (float) n);
		return computeCoxFromPoints(totalPoints, effPersonal);
	}

	private static ChanceResult computeCoxFromPoints(int totalPoints, int personalPoints)
	{
		double share = totalPoints > 0 ? clamp01(personalPoints / (double) totalPoints) : 0.0;
		double pNoTeamPurple = 1.0;
		double pNoPersonalPurple = 1.0;

		for (int r = 0; r < COX_MAX_ROLLS; r++)
		{
			int chunk = Math.max(0, Math.min(COX_MAX_POINTS_PER_ROLL, totalPoints - COX_MAX_POINTS_PER_ROLL * r));
			if (chunk <= 0)
			{
				break;
			}
			double qr = chunk / COX_POINTS_FOR_100_PCT;
			pNoTeamPurple *= (1.0 - qr);
			pNoPersonalPurple *= (1.0 - share * qr);
		}

		return new ChanceResult(1.0 - pNoTeamPurple, 1.0 - pNoPersonalPurple);
	}

	/**
	 * Tombs of Amascut (2025/2026 live two-stage diminishing returns above RL 310 & 430, 55% team purple cap).
	 */
	public static ChanceResult computeToa(int totalPoints, int personalPoints, int raidLevel, int teamSize)
	{
		int n = Math.max(1, teamSize);
		int rl = raidLevel >= 0 ? Math.min(550, raidLevel) : 300;
		int effLevel = rl;
		if (effLevel > 310)
		{
			if (effLevel > 430)
			{
				effLevel = 430 + (effLevel - 430) / 2;
			}
			effLevel = 310 + (effLevel - 310) / 3;
		}
		double denominator = 10_500.0 - 20.0 * effLevel;

		if (totalPoints <= 0 && personalPoints <= 0)
		{
			// Fallback baseline when neither companion plugin nor Varp 3606 provided points
			double pPersonal = 0.050;
			double pTeam = Math.min(0.55, pPersonal * n);
			return new ChanceResult(pTeam, pTeam / n);
		}

		int effPersonal = personalPoints >= 0 ? personalPoints : Math.round(totalPoints / (float) n);
		int effTotal = totalPoints > 0 ? Math.max(totalPoints, effPersonal) : (int) Math.min(Integer.MAX_VALUE, (long) Math.max(0, effPersonal) * n);

		double teamPct = Math.max(0.0, Math.min(55.0, effTotal / denominator));
		double teamProb = teamPct / 100.0;
		double share = (n == 1)
			? (effTotal > 0 ? clamp01(effPersonal / (double) effTotal) : 0.0)
			: (effTotal > 0 ? clamp01(effPersonal / (double) effTotal) : (1.0 / n));
		return new ChanceResult(teamProb, teamProb * share);
	}

	/**
	 * Theatre of Blood: Normal = 11% base, Hard Mode = 13% base.
	 * Pool = 18 * N + 14 points; each death subtracts 4 points from that player (floored at 0).
	 */
	public static ChanceResult computeTob(boolean hardMode, int teamSize, int personalDeaths, int totalTeamDeaths)
	{
		int n = Math.max(1, Math.min(5, teamSize));
		double baseRate = hardMode ? 0.13 : 0.11;
		double maxPool = 18.0 * n + 14.0;

		double myEarned = 18.0 + (14.0 / n);
		double myNet = Math.max(0.0, myEarned - 4.0 * Math.max(0, personalDeaths));

		int otherDeaths = Math.max(0, totalTeamDeaths - Math.max(0, personalDeaths));
		double othersMax = maxPool - myEarned;
		double othersNet = Math.max(0.0, othersMax - 4.0 * otherDeaths);

		double teamNet = myNet + othersNet;
		double teamProb = baseRate * (teamNet / maxPool);
		double share = teamNet > 0.0 ? (myNet / teamNet) : 0.0;
		return new ChanceResult(teamProb, teamProb * share);
	}

	/**
	 * The Fractured Archive (TFA): 700 total raid points, team-size-dependent base unique rate.
	 */
	public static double getTfaBaseTeamRate(int teamSize)
	{
		switch (Math.max(1, Math.min(8, teamSize)))
		{
			case 1:
			case 2:
				return 1.0 / 17.0; // 5.882%
			case 3:
				return 1.0 / 12.5; // 8.000%
			case 4:
				return 1.0 / 10.5; // 9.524%
			case 5:
				return 1.0 / 9.5;  // 10.526%
			case 6:
				return 1.0 / 8.5;  // 11.765%
			case 7:
				return 1.0 / 8.0;  // 12.500%
			case 8:
				return 1.0 / 7.5;  // 13.333%
			default:
				return 0.0625;
		}
	}

	public static ChanceResult computeTfa(int totalPoints, int personalPoints, int teamSize)
	{
		int n = Math.max(1, Math.min(8, teamSize));
		double baseTeamRate = getTfaBaseTeamRate(n);

		if (totalPoints <= 0 && personalPoints <= 0)
		{
			return new ChanceResult(baseTeamRate, baseTeamRate / n);
		}

		int effPersonal = personalPoints >= 0 ? personalPoints : (n == 1 && totalPoints > 0 ? totalPoints : Math.round(totalPoints / (float) n));
		int effTotal = totalPoints > 0 ? Math.max(totalPoints, effPersonal) : (int) Math.min(Integer.MAX_VALUE, (long) Math.max(0, effPersonal) * n);
		double teamProb = baseTeamRate * (Math.max(0, Math.min(TFA_MAX_TEAM_POINTS, effTotal)) / (double) TFA_MAX_TEAM_POINTS);
		double share = (effPersonal >= 0 && effTotal > 0)
			? clamp01(effPersonal / (double) effTotal)
			: (n == 1 ? 1.0 : (1.0 / n));
		return new ChanceResult(teamProb, teamProb * share);
	}

	public static ChanceResult computeFallback(RaidType type, int teamSize, int teamPoints, int personalPoints, int raidLevel)
	{
		if (type == null)
		{
			return new ChanceResult(0.08, 0.08 / Math.max(1, teamSize));
		}
		switch (type)
		{
			case COX:
				return computeCox(teamPoints, personalPoints, teamSize);
			case TOA:
				return computeToa(teamPoints, personalPoints, raidLevel, teamSize);
			case TOB:
				return computeTob(raidLevel == 1, teamSize, 0, 0);
			case TFA:
			default:
				return computeTfa(teamPoints, personalPoints, teamSize);
		}
	}

	public static double getDefaultBaselinePersonalProb(RaidType type)
	{
		if (type == null)
		{
			return 0.035;
		}
		switch (type)
		{
			case COX:
				return COX_DEFAULT_PERSONAL_PTS / COX_POINTS_FOR_100_PCT; // 3.458% (30k solo/share)
			case TOB:
				return 0.11 / 3.0; // 3.667% (deathless Trio)
			case TOA:
				return 0.050; // 5.000% (standard Expert)
			case TFA:
			default:
				return (1.0 / 12.5) / 3.0; // 2.667% (deathless Trio)
		}
	}

	/**
	 * Exact O(n^2) backward DP for Poisson-Binomial Mid-p Luck Percentile:
	 * 100 * (P(X < k) + 0.5 * P(X == k)). Unbiased (50.0% at neutral / 0 KC) and underflow-proof.
	 */
	public static double computeMidPLuckPercentile(double[] personalProbs, int actualMine)
	{
		int n = personalProbs == null ? 0 : personalProbs.length;
		if (n == 0)
		{
			return 50.0;
		}
		if (actualMine < 0)
		{
			return 0.0;
		}
		if (actualMine > n)
		{
			return 100.0;
		}
		int k = actualMine;
		if (n > 600)
		{
			// Fast O(n) path so large clan/all-time KC never stalls RuneLite's EDT
			double mu = 0.0;
			double var = 0.0;
			for (int i = 0; i < n; i++)
			{
				double pi = clamp01(personalProbs[i]);
				mu += pi;
				var += pi * (1.0 - pi);
			}
			if (mu <= 0.0)
			{
				return k > 0 ? 100.0 : 50.0;
			}
			if (mu <= 80.0)
			{
				// Log-space Poisson mid-P: accurate for rare raid drops at large n
				double pLess = 0.0;
				double logFact = 0.0;
				double logMu = Math.log(mu);
				for (int m = 0; m < k; m++)
				{
					if (m > 1)
					{
						logFact += Math.log(m);
					}
					pLess += Math.exp(m * logMu - mu - logFact);
				}
				if (k > 1)
				{
					logFact += Math.log(k);
				}
				double pEqual = Math.exp(k * logMu - mu - logFact);
				return Math.max(0.0, Math.min(100.0, 100.0 * (pLess + 0.5 * pEqual)));
			}
			// Normal approximation for very large expected counts (no +/-0.5 shift since mid-P)
			double sd = Math.sqrt(Math.max(1e-9, var));
			double z = (k - mu) / sd;
			return Math.max(0.0, Math.min(100.0, 100.0 * normalCdf(z)));
		}

		double[] dp = new double[n + 1];
		dp[0] = 1.0;

		for (int i = 0; i < n; i++)
		{
			double pi = clamp01(personalProbs[i]);
			double qi = 1.0 - pi;
			for (int m = i + 1; m >= 1; m--)
			{
				dp[m] = dp[m] * qi + dp[m - 1] * pi;
			}
			dp[0] *= qi;
		}

		double sum = 0.0;
		for (double v : dp)
		{
			sum += v;
		}
		double scale = sum > 0.0 ? (1.0 / sum) : 1.0;

		double pLess = 0.0;
		for (int m = 0; m < k; m++)
		{
			pLess += dp[m] * scale;
		}
		double pEqual = dp[k] * scale;
		return Math.max(0.0, Math.min(100.0, 100.0 * (pLess + 0.5 * pEqual)));
	}

	private static double normalCdf(double z)
	{
		// Abramowitz & Stegun approximation (error < 7.5e-8)
		double t = 1.0 / (1.0 + 0.2316419 * Math.abs(z));
		double d = 0.3989422804014327 * Math.exp(-z * z / 2.0);
		double p = d * t * (0.319381530 + t * (-0.356563782 + t * (1.781477937 + t * (-1.821255978 + t * 1.330274429))));
		return z >= 0.0 ? (1.0 - p) : p;
	}

	/**
	 * Expected remaining raids to roll a specific missing item with conditional purple weight w_j.
	 */
	public static double expectedKcForItem(double avgPersonalPurpleProb, double conditionalWeight)
	{
		if (!(avgPersonalPurpleProb > 0.0) || !(conditionalWeight > 0.0)
			|| !Double.isFinite(avgPersonalPurpleProb) || !Double.isFinite(conditionalWeight))
		{
			return 0.0;
		}
		return 1.0 / (avgPersonalPurpleProb * conditionalWeight);
	}

	/**
	 * Exact Weighted Coupon Collector inclusion-exclusion expected remaining KC to complete all missing items M.
	 */
	public static double expectedRemainingKcForFullClog(double avgPersonalPurpleProb, double[] missingWeights)
	{
		if (missingWeights == null || missingWeights.length == 0)
		{
			return 0.0;
		}
		if (!(avgPersonalPurpleProb > 0.0) || !Double.isFinite(avgPersonalPurpleProb) || missingWeights.length >= 31)
		{
			return 0.0;
		}
		int m = missingWeights.length;
		int limit = 1 << m;
		double expectedPurples = 0.0;
		for (int mask = 1; mask < limit; mask++)
		{
			double wSum = 0.0;
			for (int j = 0; j < m; j++)
			{
				if ((mask & (1 << j)) != 0)
				{
					wSum += missingWeights[j];
				}
			}
			if (wSum > 0.0)
			{
				int sign = (Integer.bitCount(mask) & 1) == 1 ? 1 : -1;
				expectedPurples += sign / wSum;
			}
		}
		return Math.max(0.0, expectedPurples / avgPersonalPurpleProb);
	}
}
