package org.radiotube.ghvisualize.shared.vectors

/*
 * The state (format 1) as the app wrote it when it knew one desktop only
 * (commit c5a90a8), after a run with a test desktop: the question q3, the
 * conversation t2 with a reply from the phone, the repository status, a
 * draft with a refused change, a new draft that waits, a note, and two
 * receiving keys. The keys in here were made for this and are used nowhere.
 */

/** The test desktop's instance key seeds, and when the state was saved. */
const val V1_DESKTOP_ED25519_SEED = "yURZEiCTtul9wLXPmppaapgJ16TOutHFANB4ALfduuc="
const val V1_DESKTOP_MLDSA65_SEED = "Rw/m1VFj3YzopfMKkGZxtPdv+aoDyrIEKl2RCOzYDdg="
const val V1_SAVED_AT: Long = 1800691216

/** Paired. */
const val PHONE_STATE_V1 =
    """{"version":1,"identity":{"ed25519Seed":"tUtjgaZtW76LBsGkl0dCVZH2/M213J7YrNl1ZdHQnN8=","mlDsa65Seed":"KlOvkNOwOwdFZDeXINWNsOInbtGbMm16TeyQOp1bMSg="},"r""" +
        """eceivingKeys":[{"seed":"Ur0uRdO+0kBlBdi6GS1zpYrtcP3sievtfTkikhMTNlI=","cert":"AAAAF2dodmlzdWFsaXplLWtlbS1jZXJ0LXYxAAAEwES5uI9TUYbQteKLVSccLHk0yA/LwQf7""" +
        """RBU2zaN1SjRACP6bd1jma1YTUgHVG13WboiVVSWjyLEgOp/5SxTCVf2HxDVgPvriiDS4dggsKe3AAJ4YGmRpvyBQj94Qyo2mCMyruUx7WF4DVh9kvoQpfexBVbgIORunUvzUTcYgcwUcmGj1oS/xlm""" +
        """OGMEpZlLrpcdwIkhsHsry3E/RwXAtLYemTMDMVFK2zFxHhGPJHbMezURLWG3IjhkT7jXSCD5rhhnIkfXrycWGSn9rqWHJjsfo0fDwzHpX7X2AznxdDqGesWEPpVa0ER6+iZvATU3inTy4cmo3UIW8Z""" +
        """smErfdilTz2BQLFQX0EhwJmWT0CHdP3UCcB3fXxLPQXyugvEm0fJV71cgumpAhlLOgO6VfP4TNqVVQJbmMxau97RS99JNedmoiBVdeCxNihYYeVoAA7ATjsQbwQCeVgCIekwkLRVL8nIRUlmEHU6Xn""" +
        """aTTumpf2GJqt1GILSjSgNbjiDaTfBlFzmQXKqMon9MuUkMlfKbrYiQgQsjqqlldmQDMDarrtqHVmsRioqyPkbCgrTTpb+0GlUSYAgobbLLgBckA1xFk3V1X9SoMgAKiuoUlOk2QjWgD9ChqUUxyFM1""" +
        """R5qWhWMjIwECulo6GiH7f+elLoLoS/VTKs54tr5YApaACBfMBKBEDMkqXlpLio40bOd2s5XED/MjvKksSEC5CLlgQptyGG9mgoxWMhvjjJMVG2aFrDQTNfjMjjT0f6vAYHF0HPVsxuSnKadXN5UDMp""" +
        """a5dJVIeyQDhME2PXsrU6TKsuOVxQYRIQ+Zrd35KovwR4UicWrEs8Wribrwu311Cq8HEzckKY/jHzr2G/RwTl6wcum7tHillcdbqVcqNGgmWBIFQyBwMVbYmY2cksMZhyIrilC2Oncjb6MoWx48I/WE""" +
        """n3riuyJBmc5AJw+7ejVRAQvsDoFycEM8cdbRAE9rllsQpjwJYSrkKd/nEhBJulQwCOvYW3q2Hgp5xEfhs7qSuDMEAmdUWY03RC5TsaNse+7Ad7+wBfJSPl0nO0YWPUZwrZqQCnQUszPqTsbTSHPKd0""" +
        """AozwhVrKgsXlvsPJ8lb4j5iZEcgHl4lMwYE3yrjDG0UFPaSR3Ral/llFLyoqp3ehiAnqLDVdnWNq8JWVAAy9esPS8IvYu3cRSmFERSgn7yDLCRgRnAx5vpFPrjdcngJNiGt5flERNjR8NUXBb5GPrj""" +
        """BMK5bc+wgglEsBsLsvRLyzxItSIro01Ik45Mj6njKc9aaCQIvwSzTWcLyIDFfuUggu1AAaXKM1Cacv5rlNwJv+WcQXwYsVWwPN9Dt4jVnWsSX6kpHhN1dUjTB2h0fGQJnr6yK2AVr4bEIgyUIeAyTZ""" +
        """0VWJlCehnsCb38e5EiAseqjqvYaLLISotzVtLwAUTIyLyYG2BMq8+slWAaze5CB2yjncA3ZMEYPgwKgVaazAw1jyWVw4BzNO/FoZVoJ8dWocaYmr20pTlLomUMiMwiwVmZHLsoHWZaKngHRQpZE0J1""" +
        """LSR5WNh7ZozVw30moQ6+9RKXE5YKmRumj47QYMt18b35jz6AvnqgaFQv1uhMdR0tebuy9rdDNdyM8SUquPW3ylrXUgEAAAAAa1ReDwAAAABrZtMPAAANVAAAABtnaHZpc3VhbGl6ZS1lZDI1NTE5LW""" +
        """1sZHNhNjUAAABAaA7c/02xVIwDdxMhz8apPC1qgnhMyi+hu84i+qmMDF5bX4jvSmnXwJOFpC4ch/lrVHe7m3IbZGcpWx9l8tHODAAADO06tw+xYpGHeQ7N4fw20paSFouulA0OPLxJL1kbNF1WjX2k""" +
        """rrbgcy+caGF3trdqxtRKlASNgWinhar6jWNleLimjE0LNb/cF73eRtsONHQByO2fduCmJHyB5BzUx8bwR29Kr9zNnNUbHsmi1D15XNhyAe040Kux10go+C9kx+5rkMoaUoijILiqWKRbF+OSl6HGmk""" +
        """YYefewztQPxSG1nZH/WKUbbSP+LjMRPTaMczDL8FSV/Uu6pblhKgdw1yCDBfnukhN4eFRRHQaf0vgr9FwVRjuORtvFVG5JpRfuhYaTznKd6Oe2PlthGZ88oSdvdsY0LVxhJGyVofkWpU57l1ZvLhVR""" +
        """wh7rLxUCri7ZdnbGEYrdT9j8kX5jQHqNbKrSX2p5RHGCaWiryiV5TGbbKIc3Rb6ycBVwGixz8ubKl1bhV3WoWPLEdceIK0A7lArZAUCRWUpsBBPdq9Uj/2vidtAJR6ViB/6H6tK+7WY8mbdBoK1mKG""" +
        """BBEVRXv9BUu+Sj0USmfWk+3DrHRMTuTDtHXrhv5qzFuIiItiUJaMKB50wJO5WFBtkuaaqd7ey0FOEorF3d/McRsdh2ehQI4PUZDpakAKou49jkO7utkreZM8z0tMFy6SrVtq3zo3rt2GbwbNGAfXII""" +
        """s1+kUf0BFbzJeldOa+udLi8a1u48qv0gRVwhpvfQUbcXXAaCAOt3tkDZ6gvgsiCkRN08f92H+3WiS8pe6hdwrJ0fSH+g0IpEmS/KPoxrceajtnostZOEWHZl0TEcOJ2gHLAtFToNQf9zsHhopGAtcI""" +
        """K5o0c176InUpCTaRAxY496jbCshqJxEnzPIxUUAdmEtMgKE+azsu+sXGn5wTe5qjtpFP0SjYaf+A4MoACsVcPVLUNyBzFrq94naOOZ2k0d/BAvwq13GTeCmyuz/c1JaUx+JDcULI6NBA+3XhdcDXMM""" +
        """1UA2o/ZNG/QeYWsSJmsS/qE9dAVi6NBKnFUWElAdpNrP2mSV/TGx+CHTo2VvTTiMjm74aN/DPE/zJiBc91Gq9nvyZsJ28G/YYGMhmeeNGGB9gvHS6AKxV2di4J+U19argbyvTHQsiBFXFNMhD3kfQk""" +
        """GhAbuhknrepGE4sHUn/k9dTDU1FIQpf2H0XbELFTFq75EHHp3Lq8CjfMv9EMXNI+k5/hwUy3Fdh2iV6VkHP2XImyxEaQajVO8jJfWSxUzVbykHoGEejnN2IRyl5W9+xQO3fIi3/SeQft8JpS9VOSbw""" +
        """X/ec6Q7ytCvxfuNETtS8P1fK6HetimCQ6Ktwz63FX1lm/kq5uUfvHR+MndIzFtsxa80J2Rn6OuvHdgTiWAeAek+dbXxOoY7QWm2h0+kyNt8Pa+Y6ZiMoT8kyim54Bo7aHfeYaYJAYWLydHhwFHNimp""" +
        """SsnnWich19G7/IdK5ta/vzGaIQyNpdoXmrZGUOhzfsG6BPGdSxR/OFWpq4cSAXcSAOKwOJnJLDMKvYdf+wa1d27YO7kthJf1ZPzriuFdA6JP7Gk+0VLIbGt6T8ipG5ipaDoEpNXl+p0wQb0b3UCxnJ""" +
        """wsvZjZcK1o+4FcoZzQtUfeM+mv+UmgN083lyZwY7j+htW3hK9dW9bm93z+kV0nJ2G31saQsjbnqiN0pNqO3amHNmEuwH1C+caoUs2D1IDumhGvKwBS9ToC2YhLOiQtaQXILjfEcR7HgcIWnviypEoQ""" +
        """7u59x3FrY24hR6IeeIGDDoRkS7Wcm/NeYDVqinNsB+E+Xt+LkrRXHlPCFTR4AxSYLUjMac4IEl0OEmUphsLJGraWFchQf7V8rhDgwXLk6tUZpB60t497i/aUzuny5qKpDZwxkL4POxpjqsXm6YELkN""" +
        """Oe/ZaEGmK2zA9YcvvoOn9If+qMdAOjleKNOjri9wPM5PdvBwv3B9ctMIoiE6urEDttj+3pMZaphZwxecFXnL2TaSdKrSoA25m7E8mLFMqAstAG6W9Ngo8TOtHS3kf53pUn1nAOLKoTNbjWKGrX+3kc""" +
        """c1Y6+DoauH/CxLxi10xZIzY/IJQBtI8Jx8wpcjC+8nxe6Xzwy5iY+dsgZXM3X74wNnwHTfFX16jzT++cFz78ZsWfYJPRtDq824DtfnkAoNsb8W0KUbvbEIDU/mm0AkN5N3ycV85iWM2uAoU5+uKKTE""" +
        """NfsalxFYRT25p0tYO9pXD014wZmeRCP4FfwhLMTIp1DDRNPwTw4HlT0xuIuHBLbT+55GSjar+E7Vx1bPlTTHBCkXcQaulo4z989QrP2QWQ9o9Cp6s9MgyW+VBb+Ufb21UAEz4mTW3l0atc18FO47GT""" +
        """SxLX2S2CL8T6GdGvwWPnRXeHLbBBpFZ9DRfKHQTtMncqHNS3mU1hx0TTbz9qKa/L8BB3mjSNXjEzJ+Df7lNd799fakN6+mq0eiA1XIPoyYxHdpGLP6cEEoGSSfQLKf2ewn9KjyHq3/ZmM5sDXPZZVs""" +
        """w63jH69+aqbrhxxLicXSGdpcMZwvh6kzRKWjWjcL85S+fkGLdhNUrw9KgyihZjwHQ5uIUj+KzkTjN9Om3dZQMm51kVFHl+hi+8GOeeyhRDoSyOxc52UAcaNHbcT+0BmgvPSEijijsduFsrBLGcfmlM""" +
        """G/CKqltFBaI1OQ04M36Svz51cBGd0RjHT3c976SVtwGSA7fLXSQTqICAf7Sh0wK+AzSFfJqkxJLcv5kXFnmNRM4PgBzAM96zKKnMC8SUZtK40EdZpwQmzkhfvg4t6df+jsIvoDpvqHv6Yx8blOvk+U""" +
        """lsrSmiqzxHX6CfDkyzaaLK9bOhjDi5RFqZ/4htWt/H2LfUt2hlZa+7vwz8+56a6xPYDinhaRx1BIUjdCK256otT46XPoEqcBdS9/HPWfF1CZdZjLr339WYiq20y84CaMXutYIsTF2Sy1V0SWnyCWby""" +
        """nVbBKyUov8UNqoXYd9GDrP0qgf7orKc2GEZGgnphL9tZ8COpp6OVsNsIo0EF8kN2Id80nzMDcSFRzaeUYs+D9BRwprqIMKDBk2s8lVM2OA+b643yJxZg/mIH64qi7RD7cjhy7NPV2/FMtFKEumXlOr""" +
        """wQecRIt/YuVUNbNOo2AuJ8fNpLNv5T1iZYc9x4Q4psjOZDS1QFvr4W4SW2owfwsbL1n5xezwBFNFaj1FDxPMxh04FGmyUZnEJuwJTvS2tAjHQ619Pw4comKvAI6YbiDbvYE5qxWfYElgGZ+MibZ8J0""" +
        """GGqblwtnnMalojcDXaMWGrQG7g/uFdGvVG2979Ox2Tgl1aNNuCT2mBSLgmqmCyogAT2HBnIO2BEfhUQs8N3l7FaoDLQxUjdKyE76C0tvSEoH4pxSZ9VU7p/hw6ZlAGwxJqhZDI7ww2B4eWubI+fAwA""" +
        """iz/83h1p5PahuzHioT/3g8aRhGNHokJ8ezN3nGqMsdlyEfBuPY3sVEBfuQnlrTQ3p7im4EPgQjRX3DBh3fYQvMdA+ihgh14d9ZTzeJkqhMF+pVMsIn2MqDRxwESu7e1Yk8+P5MFHEtxk+TpP5Y7Clo""" +
        """ssRh6yDeGtXrIQh1H81QkW/WCGez8Q9BuJKaGEFrn+7sSsbXI6i5C+C5NWSV1rEyXlqPzPRBp0KcjIv6CNk+mNnH/MW+Rln7TbO1Lwu2kYyppoRGrdX4iQ7N9Ub3fBl4LQXmR/S0Ge6Pou6EoX6Rmk""" +
        """hHP+qKS3HOcEMZYje6Nd6vXMfbLAqQIVOp7wAYcLCGZFZDymfctU71AY8Dy7uXTrQTAyJbxs2xYRE0kBoULTjs/vddK4F/GT48EDCGJremWnOTOwPOUx4Kr4q9ZlA9RlSaIwNNuI1eNZxGt0D3NivI""" +
        """nN2Rbdsd4mleBGwG22992DkMRUPBUonqdeNT0wNLlMoWarrlX8atDRHcBF+o1t6XcT04tbqtJBrpG0kOh/GTFLLJhkxoGMUeaWL5lmZx+GgJseLTp5Ey1eorQPkfwADnESq2eQSFPIoD8AkRL7iXsl""" +
        """ZYhB9QI8bph+3ENUe6G6gDe8y+BNX1BQ1RiXlke8TvbLFyRA/hm63jqmT+8fOEF/b1TpfN08Ahj5xEpp4z672z3OpYwn0eYdfna9fnpT9yZGvqvJYzVf5dEQ+99M3WD37UWWQK8bEcTnr4bWn6kbeY""" +
        """wqE4UgYUB2lKDTA0vMIHQWpao0QG2aEy7C1drlNB3iIFENfR6txcpVHTY/FwgsR3S3zHSv1b5ktlGlG7ebnx78O/YtBUjvTjpTLxPDAKEoTi27AoTIMn6H892146o1dbHxiaczoK1esuqHSMjMVo+j""" +
        """DYunp1lhmSXElWXNtMRnICjKL3QAUfNTF9lRfUtPR92PzmpugiybhN/APPMFkpSEsfoCIWVnbO/vRH9FXRQQoxFBUlp53+gxMl9qm53NMUmYqrGAj9H1SnN1nrvFxtTd5wAJgqy92d4AAAAAAAAAAA""" +
        """AAAAAAAAAHDhMXISg="},{"seed":"scLYsjjzAJCS4lvUNMrW7QlyoRESeGRArV5MBXEb8Ow=","cert":"AAAAF2dodmlzdWFsaXplLWtlbS1jZXJ0LXYxAAAEwBlslzdCdk+6yYDbnY0sVipjdb""" +
        """9hoTtSdD1pdSbsDUD1UazEe368cxl0ai7xGdbXxoQEVsVRV5cqOsmFZ7pmXHNUjr6myV+1imPDr8sEK6i5OLMlE3rVBCocbyYTFPE1GHFbQyUmytSiQkCmmLj0t9ugZxOsPlbIQMxrH+dJTeBLU428""" +
        """Zphjb1fbInmXK/7CwawhVhmHr6hcS+JTwtQ7Ln8xlZBiWcpcoUvigPfIBSl6hq3YwS6ToFskhEPxMnQwcjgyVvsoaSKqtggTXYYkkz5cKHYKne7LklX7ub7wPR1jeHkCTrDcc86BIuBUHMiyhQW3il""" +
        """nStTFMd5i1UktStAaoLoAXhSWIVgdQj0qKDR9WEUvayfD5Gv0cSRpMAqUqpnyXXql2wwh6E8xEc6uGVwnSbOL6xJ1CNPDbnHGsMg0sLIbAjIpXLTX3hx+Zks5ke62oKMJTBHhhSL4Wk2WBW4bZXWTC""" +
        """PW5Mg2lXZ7lYjefzFXVYIAzDMyt2BZ+GjvZ7v/aJY4XsJAnFOHZIlkz3lo0ThFers32bUrNFwRF1F6DAI1dsGy13qPu8ASiqoQCwNYomGnH5AReQoVeIg6iAkWyZkcj2RTtDh5tCjjqZtlGHCododk""" +
        """Dji93UNpjBA2PhxXvBIkJJqndQUgsVUeooD+dKKuHKLtwBr53gUOhRmZRbRBqxD5NWTofrc05QWwtZtTEMJ7miui18fa5iZP+Ulq6rc8sUYAG4SkiDXocxrzD7Pz94XbFGHa3HnCXRpmrqm6g0N1sJ""" +
        """Ap4BKgpXW6RBAQ1lONYHRoyRKdnLuafFwYD7zP8SOIulzbbZLYx3M/PbSbwjdUWSICrwlb3SzoHWJKvUBLK8A4kDhpPqKtW3ZpyUfUaBGg8ZVprZe6GDrs7XbxJ0EAjZc/mgjObqzU6UPUC1tGrwnE""" +
        """fXV6PLtE9gLT2muxibUcHrF2xcHpUiG7PplzpIZpRlPR0UekRjK7PBapFQLhlHrVCTiolAstkgF+aok358nAOMoXuVp8yYlYOjB87lAWl6YOUzMua8FhCKEjArUaZ0Td2AIpsjG3zQveDZcvHErVzw""" +
        """OpmWMOCjnPV8imCQjc0rM4ODJMewKZA2Dpk1BVKwiAaGUNy3AChwzZ/6AUlaN+IhLs/Ikj2lsU63ok7awlIGyzvLFRMM0FGBmS9bN452ZSECnhmjqYjhDGGTHaxYLoRzM1OpO6NkckOSK2xGoxyKLL""" +
        """1gBccynigThkLQnkc0JfpDv645jlOAuwBdxJxTqcAgyAqFEjg4MTv7lTBbrWEyKe3RzgwVjTqyT8nIuEMEvLO4yutHSrDJtARXS+OCJ/sXmOO8goYhtA3zUU/WKwW5PKT8l4bjpUsIWD+cXs07jLvq""" +
        """vibUhlgFUTRkQmv0Tgmsd/DgtBGEhswhG0/kvXz5HkTZaABxJ/CUB0pmaZOMItcxMlazm55LtqlAbR/yx2JCKCEcgLgYvlvYIEOkM93hcgW2E5TAPE2iSFlTy98nSl+VOl/0VccgPkFaT6z6NcG7hD""" +
        """AIs+PqR8fryOQFNh2RkENjmOQkPKoSTX2YH1l8d5pg6S76kXMW7eYlwFZr1EkVgMcFEm1BEK7c8p4sEe594DZOs/DPpvaozzYAAAAAa0nSAAAAAABrXEcAAAANVAAAABtnaHZpc3VhbGl6ZS1lZDI1""" +
        """NTE5LW1sZHNhNjUAAABA2Tdw+a2WsZYxqvJ+hm8lRXF3Zs3nufHhCOzDCGjNTmG0U/BfbwZLMfHoxHJ7kLOJFefQ4O05a/xmvx2aaIo7BgAADO1zhnIQvYyqWvyfUKV7hzgd8WOzKEy3MhvtSmYSB9""" +
        """xgYH9hYWiGNsJh9tTfsVOF28sS+O+03D+Cv94Bb4Xb51CD8Y6MMcejbNFWMXe4ODTPs9om1x+QgrUEnvGu0VrIg4pgmjKeuRlfqdu1yw6YycOXgqTQBc6Z3HQfuHF1iZdYlXilGkXmnMYPeonE/igA""" +
        """V4rLne+a8zFVJYmkLkU6OmjfjtMVvsrfqOMYwZtCVZlirPo4yWCBsO/PvOmE7WIR0QBLnVN+8nHE070riX3cmlsMtgHa8vq6+1ZlHEgs8jUYTu+xxpQja4QtTY0dbeUR5nuh7F9amgh77Yvej4LOCe""" +
        """9QgzMejdNfErZqYwabAAhYqyydau00II4Xyo9rIkgWrSG4RqT6zBKUYyohsbYoWcor0njgheC/W7xRVeUSSxvhrgW30/6ngBsbefgiMElkqIjZ/4TQDK1dGQ2C0t81zhGZ+58c0oVx1LwhszAU0TxT""" +
        """fm/TJp5Zuy18vtmblhWSnj3jh8c4GyNBZHHNMvNBiQ9v7ukOEFhYTDJX8hYO2BHVsUTfhXumy9Y4nespy3Fr1LTjvZWVPaERQEKeaiwXlj38jYn/AauJRG8cqMkm1ewVFuKmJ4Xl5Gx/TWIZwA69jt""" +
        """P/V5Xq2L620Qplb1B77/uSwk5ldcSZI2Q0ot2Ygb+5CzHZMtxwnK7K+3RbleokJZ7mSJkUot8LlJBEICBxXOvWqj+OyLpUsOFyM8bz5brEKwL3xDoCPl2tsnCJAiXrk9Fb91Od8L+egkoOTQxd9+7n""" +
        """f4eO58XJ2YNF0aq87H9SYzDdc5ABgZBFNKvdkBlE/kxYpW6CE+7kNSbsdP05dvtiHncQdpmn6LCyKcBXjQqGv59rf3/x1E3OQz8fMl77iqY1Eju7vOU/aHb09PZbXvdyjdlBIe0Qqey5dJsLCb/ATL""" +
        """pzP59J5jxrrQHS0YeMg9xVZu1YICdDZfWtAoK1FtYYhECttv4HEyUPrORTh7fq3CEtzPm8B6WLsHirWar2S5sQDq89lpqkE0h0MEUmrTNTe7X0ek+OeFlsG24lba4ZdRlB0Uq8Z+P3h4g+f59gMtDO""" +
        """ULhRBIi2sfwuyCRYCPsmEE/LJOL+1trteuZjXtcACIwKfTNsRBdlX9zVkRezXnoOyeIYwztkNK6Vjm2ZDXQGgf3eW0UXoQW+accb4aFbyTJ+rr8B5jzMYCDPkiXtjr15sJLmgeDaI4OwrOlLpa4haD""" +
        """C6xINZ/GYGbc9Z7bjhhcrPGftUZAmYHdetUTnJ6Qq83lP6nUWg4a3PWtW+0z371dWzgFujloqzaGVKppqNS1ZYeHeMQJXuBYp2Af+3XW+jjgyGlbRVvQXxSX/sk+oF3HG0Gz/3EiT284IyAVi+c09w""" +
        """2eSZRYna1il9QZFvZ4PuvQ1FQRhY2My4VZcGJJwwtPHTeAIFnBRB0uEOaZmQtKp+EedHInF1g2RRyJtBnnC40FGAkdNipYB+hi3dB3JVvqZhp1AyzBoX1Nq+p6wFXUlDNg6J1jIDl/8lQn9hunWjpH""" +
        """Nf3Lte9eoFctBgF+SGLWa0V2C+BhTSmDNpL7OeNf9xImzrUmYkpokx7HWXIdvabgvy12B5tnbj0PkfY+g7uSdGCvUw3ew+roQPrx6gS1mUFMv8E611T5lGfsqAR34lHkyFvWmxkr/nM+dkGciDplRD""" +
        """2Xho4Pwq53fkOq9qJ7F4EtV9UoR7NspGz7+alD6wsf+koMqGowsHEILJvFjJ5NmhdgSEiEcZ1hPv8asjr2FNZdFZ7HTSL9EhBUOHFhbk5wyPeTqqeAeAcyEZ20EO7Gr0lBRe4bi911ruvkCC/NhHK+""" +
        """HEMrX5XmX8FsPaKvkeapWgxChdG77kma0M5WPVOOVPJyigyjLToSWOuFI1v4sjTTzf01nW1e7JVSLs3NILGZt9sJgy22Bn5FYuA8Fk5duh1fxnMUJKWeb8YGMHFuJ0wTeJh5Nh3xO+5RwjzDdcutth""" +
        """atYelmcwjHUDkexkCxenUyCBi85Pugm3Rj8ZAXyIf9Z164RHFV1Q9XpKf4i0Yfxbe6uCVsFo42cuhA9CzpaedtK3A+AoKfUbd8xWU632tUhfFCeav6OgdRKcCJdHXZeQRftMLSM+l2sCoYxwzqlK8a""" +
        """N0D4hiMyyin306U1FadH9GSawyXSV7qRrV8VTvwWoRcUXkEP8cJAI+GB+lr9CJhK96HmXa6fYTAtxRJnRw+5CNGT4WxK/LeSb76naXb6rJ/pdfkC35JWL9p/ZOZX3PCyigiCxN1IPkcpoWv4UAWKJD""" +
        """i6Wqt3m4Zq3fqe/E+ifhCCcxms8hSQEM9cZ0ecJnX8pzyDsjL9b/zD5zSHE/SfkGqY6Ge2W+hH/BbWj5Q0NlgNcLlMklbt9JFQzbvvjVqkpyZ9I0a21sNJpXGQVSo1O+PDcGFQHtHIkLDvbrxH2XgX""" +
        """Zz+AqJtA21UMMJJ3KCLYDb6DQcuHHE8w1VVYw7zyQ3fsl6zQ+/Ppo1LACeKJ5D71WINeYiHhWYYSm1697poQqq0pDPt4EBhGxppnhZ1JnMY7pPTafuksyrUFPxG/rfgTCXr9eCz3xHh4XC6iwaim4y""" +
        """ns273nq4AVjHV3qQDOLf9SHXYfPPsg06f1dnAZ1udjNfNcuQCVV5CB3leDjI4crZ757m8SZXCjHMaeIARUap1dqP3RCLs+dsROvmNnezwyGB9gHIK5AhGfBzlg/5KUAXqLsrwk4UIUho3hv6BILXnF""" +
        """Xl4AEaqbY7/e/GsCPi6N6zt+cUPYSERvAT6zE2ekhahSS4O4cwtFBouF2XITC8h1u5WBW2pVtDvCpAxblZPnClYXA3o7jbgDNeGRoSyxdramn4dot6HfyOMwQjPw4mwLKlj54SUwQoGsfGYhVIexXw""" +
        """lhHO2D7irkbENZJSDwhQq+BvAPl3/WIiV32OFdnLvOzA16zFWU+KwNH5fINDZoNQ5QZzg47f2Gm1yA0SKPu/tuCxI1IjgM4cj1i6fSfYzcXZIXcnYZBvaDvP+eEEQYvnOW6/awlU1TWPA8ZWqSQiqW""" +
        """GnEu4TvxxW6t9UQTnh6VMACJ85jHVH4TkbEFwaW23aNBSdhidmm4w5l6G7KFCAsRma31twREt+/rJYgzycjdKzF9SO1HNAZ5Z8V2OyNhJ/V/x/sPqmFLe/MccYWX4R0yH9h7wguXV6bvOaw5es+AUs""" +
        """9P0YdV7uUNLiil1MUR+0z8uCKeJNh+NVUarXXewXKVR7dVY4Jmz1vnZPWB5xhAORQ0T/aLtKHhOkTaeBUPKLfwab+KieKqOut0wITVV1H5PvhnIs6HfgFSiPIrDKcpZMz55Z+GK044xIVq1fg1meLF""" +
        """nOW2LScCO2a+Htfx2kydOJuoAKro6/NuXKL9oXwiMv9pejDcn5yiWgKBRg8C7B6j3x0NobGKcNWN+0pb0hyY9bQzQyZj/vV3WsXmFwVKxWGCOwr8lzA9XMSeas4lOrtBNpU+ijdUDMUdcKpoKv7aY8""" +
        """GZ8ZWCx+1W+Qgyt9+ZeVmPuUlwEqCeLDBrwmbhRrY8ze6VIIOOD4w8cY+/76q/jCO+wZCjnjJFZmSS8YYlLw5sgU4I8NLp2mApVufnVyYeSSbWBv7DY+khP94Y6dCxpdrYpQXY+bnlm50Tb14xZ+Dm""" +
        """xy+GC9dJXokypPKdPRXcRYVSZC+m2D1t7GcIX1u+W/7JXskhrk6scUP/vgpogJc8DGxEcYSUkMbR8k4jwvbIVDc61l82Cq0pawhfg6GYuwzcsEA2VEwggkGcWHXXLvnh4iywFYVKt6IHs/qn3VkUeL""" +
        """akbmM0/X6CeDIjmnmFSzBkZhDZSp12d7+LH7/sG7pEPNVv0P+E46lBi6uprboHGO9KwnmN5ojaSzuwbL+1rD7TVkAM2+sRwKyRk5MHheKRf/dQ7aiqTR2YVXfSOc4SNnt/C+Ai0tV6hWBjO31Kl8g5""" +
        """bxcV/LL7CITubyxng7cS6jR6MWSBM07OoDNy+7EIDl/mEDN7RMvAC99ZEXm6S0mMtx2AMsKdtzEzwx1KCb4dFlcNazGR6R3+yTluj/PEGjgIDQqNJID29sgMWylQULmCw+dJPqN+lpwvLlEcwlqR07""" +
        """21UoaO21839lwimMEyy8KLQuaRv8KvJDML3afTQEVJJcUu2CmqpX/40Yj3R5pw+cMQVpmMMzWHTw3lAQaHK/fLGOYhN+RQ7NhJIfSbArNgw+Pqix/P2eikuQaL3EM+9OFPFXjlCcjyqpLf1042nLbD""" +
        """eswAG7j2VhMUYNnqxnsjvCU+UkDW+3+9EU6CV+6lexrA0l4cY6NokLYKxZHfcqohXckkC3M5eXxuYaeSwE4SxkKhkEkg8mLEShc6ERFRuMkcbK4/RLbJbdFCpE0O4jge4AAAAAAAAAAAAAAAAAAAAA""" +
        """AAAAAAAAAAAAAAAFBxAUGRw="}],"publishedKeyId":"63096b6d10c21872587febed62412b21","bucket":{"endpoint":"https://s3.eu-north-1.amazonaws.com","region":"e""" +
        """u-north-1","bucket":"my-bucket","pathStyle":false},"credentials":{"accessKey":"AKIDPHONE","secretKey":"phone-secret"},"pairing":{"prefix":"ghvisualize""" +
        """/e8c1f26f65adcd40462bf609603f68fc","desktopKey":"ghvisualize-ed25519-mldsa65 AAAAG2dodmlzdWFsaXplLWVkMjU1MTktbWxkc2E2NQAAACD/e4TCJnefB5v3ixdoZK3BSu0Yk""" +
        """6DyyleYYISXoCqudwAAB6BCvAzTBUAyZ+LKHGZLxmiZJhlMctfCdkwtpB5q69aV7hCU579g5K9zqnEZc2UxQ/tCZad9VruPG3LBTgcxJT6QS6tLAfpMAwm3HaB9/eLomEq0PhCPI4t8j5sBrSYuF8X""" +
        """tEkgZDjoLG779Ezic5jkBmXsMWf9NVeggxRzVwpzkN8DSdsiYxvsWEmmA8GRZ2VwZoqJxl9uT61iqz0LYXIXAfT1nwT/2UcDgOTYMLlBf2qegpunGigdoN5ta/041SUxRMpuThTQFSmGRrRQtYUWc7""" +
        """LgF/tlJHv1y5ubhBqW9svXOebOz/SEuUjZ26Iw7vOQRDLS4FgzlX1C3i3WFxMm7uFLtcjyiWJcRUFde5Rl+QECYtFtAWpUz8vC5XdrefS4XDMJ3yUNRZ4PnpOJLmiRdvRfAE4F9pKniwiZhOBPpHo9""" +
        """HiRFFV8aDS/Ry4V4wONf8U3/5gT+c1PBYJ7T5UErBPH41RnOguo2VnaGcmbDRIyQnlh4XCf/oUJFR7ImHZmyw4vrNUYRkYEPYuKspLTz6zoraEDWvejDV1OHIrY2AVH/eQ7MJmISVDBCZeGnElnNH2""" +
        """QK72g+g0P3964dtGTDT/K4EGtXfH9yF52GgcO3D75N1lWJvDbDAJlnsyXsQ670Dk6iavtodO5MqIaGF0kt3NKHJqeeXz+2iCfvW5EujpJ3LWkC3c+5lcX81TISWDVnP+3zlFBhPMT7d1UtYgB2P3ML""" +
        """f9D0tFXc9XIZqDvVtjNGarKjUtZsWN7ARwjK0NGFBd3l39jiDYYnCWQCh+9xaEV7jU9qnMuJk7TX9Laoxo4DnCLsTjC0EwMMklvrMQFH1OI8HGycERC/rowIRhhw/DjndCwMpJd2LJbuxgJYMw+XgK""" +
        """bq5Btrev5mKQNNS+ze0G5n0J3n5/Uurb3fxPNrOvxIgyhZ5cod2LGczpma53q88DsyforR5y6Q7Ihmj8Fer1zBeSQOKru9YzOpLz/AUz+WmzFdvjQus4gfRU1RXb56fPQFFy1STmsusVpvoU5DvMr1""" +
        """JmzVZ1JoMNErCyttBZNX+/nG3PlbwWCeI8S9zlKJMThL/WJh6TerEYIB+dF4/q2mRRJ71EVkxp2chlt6XcMi84nTsDluQgXwn3MOWYcoZqYdPiiCStloJHqoPMswYstwm9JLIVX2o4XA+xRhjqnmHr""" +
        """dTrKMh9kOVlVlxN1BnmT/H6Td+oVbUZqZIj340AhoDj4oY8Pr2rSBuXWmlWJ5w9xt3jj1le52E77LmtKV9+RN7THhjsCYw1ucaaeTtvNR3bHfVzYNDDxgLnrjacvoCcZ96sMS+F2ilN3lGA+YMxH2F""" +
        """WUIhCi0IS76BYexOfJIM58hs5bVoq7MvqO/LNLg2mWhO+IQSMQjE7/6examBx+/V0ebqIbXtlHj99G8Hy37gGUOMoVqNtUYozkZdA3csPSPHEuwBr37HwdQrioH4Scbz/Ub1830PhzjQ23gz34yJu5""" +
        """+gjSGufeqgnnXwgBPBd7vkmbw6YtePKDOLYkogDe6rJWOCXl2G6xeM+3YMOeX6mDwhH2rTs7fYoavMphyXr8x11HWAVbAwDLcpmw00/cm4WxxAGc/IK7ZONcMD8kT07xFuAFRmIp2DwViN54276g0h""" +
        """DjR9FqT+HDVoQ1T+c2kREu5JQXm74OV/eU6ibhe4QDdDoYinMOf349bKEAxJU3ZPVgFy0ziC7RClAzSAxgbkY78tbi9UUPuvZPL9sToPdNnVaEUHhBsa2p+Fkp72mmGHOSpB9+PB8gylc+nsnWVCT4""" +
        """czon1vUhKC9uh9hsvAt/1fulH5hhBiZtlMMDyvFkSg/DdA5lQDU5uqUz82P/8Bw6mN84ESjJ3JlhAve3ALbxYi4mC4P1EnR8PTEYpdguiDgdmkAbNoRYwhZEp5wy+tBH2oln/JaEQx2f2533FeJtgp""" +
        """rWh8FV1vq6JhOZW38tLnKH5mo7viXVWKpiypq2A6FXN72j83xU78E3u4y2mPHvMbaBYc/0LGl3EWvpj1ppCE+PaS/HR5dr5DJvs2Sd59z5bYheFMSpLb+i52SizXvqWW0Tcvy1qyG0ScJ8rB7GL6el""" +
        """zxgCLDQ0pUFMKHzk3aU3qqv0yV8Fia18/IxtLL33L2l7THTIBG9BCwo+IKhov4itkEUElQsaua9j0kf1QZBB47bxhOirTllLGQf+tGmWWI2rdJCGyMtfZZGisBo7OsWs17jfzZFS4La5QUyqno2qfn""" +
        """UCNqHSlSwG5cl/C49aOCVvGImT9qH5AInmvxxHw08kgAxTqNlzzFztOdNn2Af6XvU0fQm8mTvrOMFnZJXR42wyaXgq5Dd4zhiCDK4XVxgsvvs+meRcUzW/AZCdCWW4lo/QImqpn75SmS7wc1ctKTmZ""" +
        """4Fm3ziUpfE0dmAqooAgj6mZBjNtaK6eulKPzkcwOolV/j5U+d3/YS922/xGGr+yInj3XmHHlAKg8pEumjLOv9hP1T+OrjTRkJ2wSqd3UJj2pmqstR6PodBx61kFJVAhS4txg37z2SN97OApb/OqJCL""" +
        """tIvPelz5f3PD2Nu46Vvy+5MXb08HsuEjhrBX+W4Y1pbaGd+Ldc62UYC6J3jko6ofNJ5eCSOyGZw==","desktopFingerprint":"SHA256:sAb8oD0+/UtvpdstHyFEDmOf0G8chXvFh7FndYTcDE""" +
        """8","requestObject":"ghvisualize/e8c1f26f65adcd40462bf609603f68fc/pairing/13b7e87b3cfda3fc22b12b660aacd16c.req","status":"Paired","requestedAt":1800000""" +
        """000,"pairedAt":1800000004},"seen":{"ids":{"ca063a8e4a42a9fe0b264b292a15411e":1800000003,"5bc1bf6058074e226b176f4a5e6d8965":1800000002,"9dec80285633d81""" +
        """b06df59d124539fea":1800000001,"efee2453e96b35f13860a3f4d8396d7f":1800000004,"41e0bfb91e08cdfb6d1f5477d030f2d3":1800000015,"db5ed34368cd58cc52234119d65""" +
        """bef76":1800691216}},"items":[{"key":"repos","outgoing":false,"sentAt":1800000003,"receivedAt":1800000004,"payload":"{\"v\":1,\"type\":\"repos\",\"repo""" +
        """s\":{\"at\":1800000002,\"repos\":[{\"name\":\"o/app\",\"url\":\"\",\"path\":\"/home/u/src/app\",\"fetched_at\":0,\"default_branch\":\"\",\"open_prs\":""" +
        """0,\"prs\":[],\"commits\":[]}]},\"drafts_on\":true}","unread":false,"confirmed":false,"saidBefore":null},{"key":"conversation:t2","outgoing":false,"sen""" +
        """tAt":1800000002,"receivedAt":1800000004,"payload":"{\"v\":1,\"type\":\"conversation\",\"conversation\":{\"version\":1,\"id\":\"t2\",\"title\":\"Fix th""" +
        """e CI\",\"to\":\"\",\"kind\":\"question\",\"messages\":[{\"from\":\"user\",\"name\":\"\",\"body\":\"Fix the CI\",\"at\":\"\",\"attachments\":[]},{\"fro""" +
        """m\":\"agent\",\"name\":\"claude\",\"body\":\"Which one?\",\"at\":\"\",\"attachments\":[]}],\"status\":\"open\",\"created_at\":\"\"}}","unread":false,"""" +
        """confirmed":false,"saidBefore":null},{"key":"question:q3","outgoing":false,"sentAt":1800000001,"receivedAt":1800000004,"payload":"{\"v\":1,\"type\":\"q""" +
        """uestion\",\"question\":{\"version\":1,\"id\":\"q3\",\"title\":\"Ship it?\",\"body\":\"\",\"asked_by\":\"claude\",\"options\":[{\"label\":\"Yes\",\"des""" +
        """cription\":\"\"},{\"label\":\"No\",\"description\":\"\"}],\"multiple\":false,\"text\":\"optional\",\"note\":\"\",\"status\":\"pending\",\"created_at\"""" +
        """:\"\"}}","unread":true,"confirmed":false,"saidBefore":null},{"key":"sent:4d813e7cd50a17dc","outgoing":true,"sentAt":1800000014,"receivedAt":1800000014""" +
        ""","payload":"{\"v\":1,\"type\":\"reply\",\"body\":\"The nightly one\",\"conversation_id\":\"t2\"}","unread":false,"confirmed":false,"saidBefore":0},{"k""" +
        """ey":"drafts","outgoing":false,"sentAt":1800000015,"receivedAt":1800691215,"payload":"{\"v\":1,\"type\":\"drafts\",\"drafts\":{\"list\":[{\"id\":\"t1\"""" +
        """,\"rev\":\"r2\",\"kind\":\"task\",\"title\":\"The parser\",\"to\":\"\",\"text\":\"Theirs\",\"cut\":false,\"attachments\":[],\"saved_at\":\"\"}],\"more""" +
        """\":0,\"done\":[{\"request\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\",\"refused\":\"changed meanwhile.\"}]}}","unread":false,"confirmed":false,"saidBefore"""" +
        """:null},{"key":"message:db5ed34368cd58cc52234119d65bef76","outgoing":false,"sentAt":1800691216,"receivedAt":1800691216,"payload":"{\"v\":1,\"type\":\"t""" +
        """ext\",\"body\":\"Hello from the desktop\"}","unread":true,"confirmed":false,"saidBefore":null}],"draftOps":[{"request":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa""" +
        """aa","payload":"{\"v\":1,\"type\":\"draft-save\",\"body\":\"Mine\",\"conversation_id\":\"t1\",\"request\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\",\"rev\":""" +
        """\"r1\",\"kind\":\"task\",\"send\":false}","madeAt":1800000014,"sentAt":1800000014,"refused":"changed meanwhile."},{"request":"bbbbbbbbbbbbbbbbbbbbbbbb""" +
        """bbbbbbbb","payload":"{\"v\":1,\"type\":\"draft-save\",\"body\":\"Why?\",\"request\":\"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb\",\"kind\":\"question\",\"repo\""" +
        """":\"o/app\",\"send\":false}","madeAt":1800691215,"sentAt":1800691215,"refused":null}],"draftsOfferSeen":1800000003}"""

/** The same phone after unpairing. */
const val PHONE_STATE_V1_UNPAIRED =
    """{"version":1,"identity":{"ed25519Seed":"tUtjgaZtW76LBsGkl0dCVZH2/M213J7YrNl1ZdHQnN8=","mlDsa65Seed":"KlOvkNOwOwdFZDeXINWNsOInbtGbMm16TeyQOp1bMSg="},"r""" +
        """eceivingKeys":[{"seed":"Ur0uRdO+0kBlBdi6GS1zpYrtcP3sievtfTkikhMTNlI=","cert":"AAAAF2dodmlzdWFsaXplLWtlbS1jZXJ0LXYxAAAEwES5uI9TUYbQteKLVSccLHk0yA/LwQf7""" +
        """RBU2zaN1SjRACP6bd1jma1YTUgHVG13WboiVVSWjyLEgOp/5SxTCVf2HxDVgPvriiDS4dggsKe3AAJ4YGmRpvyBQj94Qyo2mCMyruUx7WF4DVh9kvoQpfexBVbgIORunUvzUTcYgcwUcmGj1oS/xlm""" +
        """OGMEpZlLrpcdwIkhsHsry3E/RwXAtLYemTMDMVFK2zFxHhGPJHbMezURLWG3IjhkT7jXSCD5rhhnIkfXrycWGSn9rqWHJjsfo0fDwzHpX7X2AznxdDqGesWEPpVa0ER6+iZvATU3inTy4cmo3UIW8Z""" +
        """smErfdilTz2BQLFQX0EhwJmWT0CHdP3UCcB3fXxLPQXyugvEm0fJV71cgumpAhlLOgO6VfP4TNqVVQJbmMxau97RS99JNedmoiBVdeCxNihYYeVoAA7ATjsQbwQCeVgCIekwkLRVL8nIRUlmEHU6Xn""" +
        """aTTumpf2GJqt1GILSjSgNbjiDaTfBlFzmQXKqMon9MuUkMlfKbrYiQgQsjqqlldmQDMDarrtqHVmsRioqyPkbCgrTTpb+0GlUSYAgobbLLgBckA1xFk3V1X9SoMgAKiuoUlOk2QjWgD9ChqUUxyFM1""" +
        """R5qWhWMjIwECulo6GiH7f+elLoLoS/VTKs54tr5YApaACBfMBKBEDMkqXlpLio40bOd2s5XED/MjvKksSEC5CLlgQptyGG9mgoxWMhvjjJMVG2aFrDQTNfjMjjT0f6vAYHF0HPVsxuSnKadXN5UDMp""" +
        """a5dJVIeyQDhME2PXsrU6TKsuOVxQYRIQ+Zrd35KovwR4UicWrEs8Wribrwu311Cq8HEzckKY/jHzr2G/RwTl6wcum7tHillcdbqVcqNGgmWBIFQyBwMVbYmY2cksMZhyIrilC2Oncjb6MoWx48I/WE""" +
        """n3riuyJBmc5AJw+7ejVRAQvsDoFycEM8cdbRAE9rllsQpjwJYSrkKd/nEhBJulQwCOvYW3q2Hgp5xEfhs7qSuDMEAmdUWY03RC5TsaNse+7Ad7+wBfJSPl0nO0YWPUZwrZqQCnQUszPqTsbTSHPKd0""" +
        """AozwhVrKgsXlvsPJ8lb4j5iZEcgHl4lMwYE3yrjDG0UFPaSR3Ral/llFLyoqp3ehiAnqLDVdnWNq8JWVAAy9esPS8IvYu3cRSmFERSgn7yDLCRgRnAx5vpFPrjdcngJNiGt5flERNjR8NUXBb5GPrj""" +
        """BMK5bc+wgglEsBsLsvRLyzxItSIro01Ik45Mj6njKc9aaCQIvwSzTWcLyIDFfuUggu1AAaXKM1Cacv5rlNwJv+WcQXwYsVWwPN9Dt4jVnWsSX6kpHhN1dUjTB2h0fGQJnr6yK2AVr4bEIgyUIeAyTZ""" +
        """0VWJlCehnsCb38e5EiAseqjqvYaLLISotzVtLwAUTIyLyYG2BMq8+slWAaze5CB2yjncA3ZMEYPgwKgVaazAw1jyWVw4BzNO/FoZVoJ8dWocaYmr20pTlLomUMiMwiwVmZHLsoHWZaKngHRQpZE0J1""" +
        """LSR5WNh7ZozVw30moQ6+9RKXE5YKmRumj47QYMt18b35jz6AvnqgaFQv1uhMdR0tebuy9rdDNdyM8SUquPW3ylrXUgEAAAAAa1ReDwAAAABrZtMPAAANVAAAABtnaHZpc3VhbGl6ZS1lZDI1NTE5LW""" +
        """1sZHNhNjUAAABAaA7c/02xVIwDdxMhz8apPC1qgnhMyi+hu84i+qmMDF5bX4jvSmnXwJOFpC4ch/lrVHe7m3IbZGcpWx9l8tHODAAADO06tw+xYpGHeQ7N4fw20paSFouulA0OPLxJL1kbNF1WjX2k""" +
        """rrbgcy+caGF3trdqxtRKlASNgWinhar6jWNleLimjE0LNb/cF73eRtsONHQByO2fduCmJHyB5BzUx8bwR29Kr9zNnNUbHsmi1D15XNhyAe040Kux10go+C9kx+5rkMoaUoijILiqWKRbF+OSl6HGmk""" +
        """YYefewztQPxSG1nZH/WKUbbSP+LjMRPTaMczDL8FSV/Uu6pblhKgdw1yCDBfnukhN4eFRRHQaf0vgr9FwVRjuORtvFVG5JpRfuhYaTznKd6Oe2PlthGZ88oSdvdsY0LVxhJGyVofkWpU57l1ZvLhVR""" +
        """wh7rLxUCri7ZdnbGEYrdT9j8kX5jQHqNbKrSX2p5RHGCaWiryiV5TGbbKIc3Rb6ycBVwGixz8ubKl1bhV3WoWPLEdceIK0A7lArZAUCRWUpsBBPdq9Uj/2vidtAJR6ViB/6H6tK+7WY8mbdBoK1mKG""" +
        """BBEVRXv9BUu+Sj0USmfWk+3DrHRMTuTDtHXrhv5qzFuIiItiUJaMKB50wJO5WFBtkuaaqd7ey0FOEorF3d/McRsdh2ehQI4PUZDpakAKou49jkO7utkreZM8z0tMFy6SrVtq3zo3rt2GbwbNGAfXII""" +
        """s1+kUf0BFbzJeldOa+udLi8a1u48qv0gRVwhpvfQUbcXXAaCAOt3tkDZ6gvgsiCkRN08f92H+3WiS8pe6hdwrJ0fSH+g0IpEmS/KPoxrceajtnostZOEWHZl0TEcOJ2gHLAtFToNQf9zsHhopGAtcI""" +
        """K5o0c176InUpCTaRAxY496jbCshqJxEnzPIxUUAdmEtMgKE+azsu+sXGn5wTe5qjtpFP0SjYaf+A4MoACsVcPVLUNyBzFrq94naOOZ2k0d/BAvwq13GTeCmyuz/c1JaUx+JDcULI6NBA+3XhdcDXMM""" +
        """1UA2o/ZNG/QeYWsSJmsS/qE9dAVi6NBKnFUWElAdpNrP2mSV/TGx+CHTo2VvTTiMjm74aN/DPE/zJiBc91Gq9nvyZsJ28G/YYGMhmeeNGGB9gvHS6AKxV2di4J+U19argbyvTHQsiBFXFNMhD3kfQk""" +
        """GhAbuhknrepGE4sHUn/k9dTDU1FIQpf2H0XbELFTFq75EHHp3Lq8CjfMv9EMXNI+k5/hwUy3Fdh2iV6VkHP2XImyxEaQajVO8jJfWSxUzVbykHoGEejnN2IRyl5W9+xQO3fIi3/SeQft8JpS9VOSbw""" +
        """X/ec6Q7ytCvxfuNETtS8P1fK6HetimCQ6Ktwz63FX1lm/kq5uUfvHR+MndIzFtsxa80J2Rn6OuvHdgTiWAeAek+dbXxOoY7QWm2h0+kyNt8Pa+Y6ZiMoT8kyim54Bo7aHfeYaYJAYWLydHhwFHNimp""" +
        """SsnnWich19G7/IdK5ta/vzGaIQyNpdoXmrZGUOhzfsG6BPGdSxR/OFWpq4cSAXcSAOKwOJnJLDMKvYdf+wa1d27YO7kthJf1ZPzriuFdA6JP7Gk+0VLIbGt6T8ipG5ipaDoEpNXl+p0wQb0b3UCxnJ""" +
        """wsvZjZcK1o+4FcoZzQtUfeM+mv+UmgN083lyZwY7j+htW3hK9dW9bm93z+kV0nJ2G31saQsjbnqiN0pNqO3amHNmEuwH1C+caoUs2D1IDumhGvKwBS9ToC2YhLOiQtaQXILjfEcR7HgcIWnviypEoQ""" +
        """7u59x3FrY24hR6IeeIGDDoRkS7Wcm/NeYDVqinNsB+E+Xt+LkrRXHlPCFTR4AxSYLUjMac4IEl0OEmUphsLJGraWFchQf7V8rhDgwXLk6tUZpB60t497i/aUzuny5qKpDZwxkL4POxpjqsXm6YELkN""" +
        """Oe/ZaEGmK2zA9YcvvoOn9If+qMdAOjleKNOjri9wPM5PdvBwv3B9ctMIoiE6urEDttj+3pMZaphZwxecFXnL2TaSdKrSoA25m7E8mLFMqAstAG6W9Ngo8TOtHS3kf53pUn1nAOLKoTNbjWKGrX+3kc""" +
        """c1Y6+DoauH/CxLxi10xZIzY/IJQBtI8Jx8wpcjC+8nxe6Xzwy5iY+dsgZXM3X74wNnwHTfFX16jzT++cFz78ZsWfYJPRtDq824DtfnkAoNsb8W0KUbvbEIDU/mm0AkN5N3ycV85iWM2uAoU5+uKKTE""" +
        """NfsalxFYRT25p0tYO9pXD014wZmeRCP4FfwhLMTIp1DDRNPwTw4HlT0xuIuHBLbT+55GSjar+E7Vx1bPlTTHBCkXcQaulo4z989QrP2QWQ9o9Cp6s9MgyW+VBb+Ufb21UAEz4mTW3l0atc18FO47GT""" +
        """SxLX2S2CL8T6GdGvwWPnRXeHLbBBpFZ9DRfKHQTtMncqHNS3mU1hx0TTbz9qKa/L8BB3mjSNXjEzJ+Df7lNd799fakN6+mq0eiA1XIPoyYxHdpGLP6cEEoGSSfQLKf2ewn9KjyHq3/ZmM5sDXPZZVs""" +
        """w63jH69+aqbrhxxLicXSGdpcMZwvh6kzRKWjWjcL85S+fkGLdhNUrw9KgyihZjwHQ5uIUj+KzkTjN9Om3dZQMm51kVFHl+hi+8GOeeyhRDoSyOxc52UAcaNHbcT+0BmgvPSEijijsduFsrBLGcfmlM""" +
        """G/CKqltFBaI1OQ04M36Svz51cBGd0RjHT3c976SVtwGSA7fLXSQTqICAf7Sh0wK+AzSFfJqkxJLcv5kXFnmNRM4PgBzAM96zKKnMC8SUZtK40EdZpwQmzkhfvg4t6df+jsIvoDpvqHv6Yx8blOvk+U""" +
        """lsrSmiqzxHX6CfDkyzaaLK9bOhjDi5RFqZ/4htWt/H2LfUt2hlZa+7vwz8+56a6xPYDinhaRx1BIUjdCK256otT46XPoEqcBdS9/HPWfF1CZdZjLr339WYiq20y84CaMXutYIsTF2Sy1V0SWnyCWby""" +
        """nVbBKyUov8UNqoXYd9GDrP0qgf7orKc2GEZGgnphL9tZ8COpp6OVsNsIo0EF8kN2Id80nzMDcSFRzaeUYs+D9BRwprqIMKDBk2s8lVM2OA+b643yJxZg/mIH64qi7RD7cjhy7NPV2/FMtFKEumXlOr""" +
        """wQecRIt/YuVUNbNOo2AuJ8fNpLNv5T1iZYc9x4Q4psjOZDS1QFvr4W4SW2owfwsbL1n5xezwBFNFaj1FDxPMxh04FGmyUZnEJuwJTvS2tAjHQ619Pw4comKvAI6YbiDbvYE5qxWfYElgGZ+MibZ8J0""" +
        """GGqblwtnnMalojcDXaMWGrQG7g/uFdGvVG2979Ox2Tgl1aNNuCT2mBSLgmqmCyogAT2HBnIO2BEfhUQs8N3l7FaoDLQxUjdKyE76C0tvSEoH4pxSZ9VU7p/hw6ZlAGwxJqhZDI7ww2B4eWubI+fAwA""" +
        """iz/83h1p5PahuzHioT/3g8aRhGNHokJ8ezN3nGqMsdlyEfBuPY3sVEBfuQnlrTQ3p7im4EPgQjRX3DBh3fYQvMdA+ihgh14d9ZTzeJkqhMF+pVMsIn2MqDRxwESu7e1Yk8+P5MFHEtxk+TpP5Y7Clo""" +
        """ssRh6yDeGtXrIQh1H81QkW/WCGez8Q9BuJKaGEFrn+7sSsbXI6i5C+C5NWSV1rEyXlqPzPRBp0KcjIv6CNk+mNnH/MW+Rln7TbO1Lwu2kYyppoRGrdX4iQ7N9Ub3fBl4LQXmR/S0Ge6Pou6EoX6Rmk""" +
        """hHP+qKS3HOcEMZYje6Nd6vXMfbLAqQIVOp7wAYcLCGZFZDymfctU71AY8Dy7uXTrQTAyJbxs2xYRE0kBoULTjs/vddK4F/GT48EDCGJremWnOTOwPOUx4Kr4q9ZlA9RlSaIwNNuI1eNZxGt0D3NivI""" +
        """nN2Rbdsd4mleBGwG22992DkMRUPBUonqdeNT0wNLlMoWarrlX8atDRHcBF+o1t6XcT04tbqtJBrpG0kOh/GTFLLJhkxoGMUeaWL5lmZx+GgJseLTp5Ey1eorQPkfwADnESq2eQSFPIoD8AkRL7iXsl""" +
        """ZYhB9QI8bph+3ENUe6G6gDe8y+BNX1BQ1RiXlke8TvbLFyRA/hm63jqmT+8fOEF/b1TpfN08Ahj5xEpp4z672z3OpYwn0eYdfna9fnpT9yZGvqvJYzVf5dEQ+99M3WD37UWWQK8bEcTnr4bWn6kbeY""" +
        """wqE4UgYUB2lKDTA0vMIHQWpao0QG2aEy7C1drlNB3iIFENfR6txcpVHTY/FwgsR3S3zHSv1b5ktlGlG7ebnx78O/YtBUjvTjpTLxPDAKEoTi27AoTIMn6H892146o1dbHxiaczoK1esuqHSMjMVo+j""" +
        """DYunp1lhmSXElWXNtMRnICjKL3QAUfNTF9lRfUtPR92PzmpugiybhN/APPMFkpSEsfoCIWVnbO/vRH9FXRQQoxFBUlp53+gxMl9qm53NMUmYqrGAj9H1SnN1nrvFxtTd5wAJgqy92d4AAAAAAAAAAA""" +
        """AAAAAAAAAHDhMXISg="},{"seed":"scLYsjjzAJCS4lvUNMrW7QlyoRESeGRArV5MBXEb8Ow=","cert":"AAAAF2dodmlzdWFsaXplLWtlbS1jZXJ0LXYxAAAEwBlslzdCdk+6yYDbnY0sVipjdb""" +
        """9hoTtSdD1pdSbsDUD1UazEe368cxl0ai7xGdbXxoQEVsVRV5cqOsmFZ7pmXHNUjr6myV+1imPDr8sEK6i5OLMlE3rVBCocbyYTFPE1GHFbQyUmytSiQkCmmLj0t9ugZxOsPlbIQMxrH+dJTeBLU428""" +
        """Zphjb1fbInmXK/7CwawhVhmHr6hcS+JTwtQ7Ln8xlZBiWcpcoUvigPfIBSl6hq3YwS6ToFskhEPxMnQwcjgyVvsoaSKqtggTXYYkkz5cKHYKne7LklX7ub7wPR1jeHkCTrDcc86BIuBUHMiyhQW3il""" +
        """nStTFMd5i1UktStAaoLoAXhSWIVgdQj0qKDR9WEUvayfD5Gv0cSRpMAqUqpnyXXql2wwh6E8xEc6uGVwnSbOL6xJ1CNPDbnHGsMg0sLIbAjIpXLTX3hx+Zks5ke62oKMJTBHhhSL4Wk2WBW4bZXWTC""" +
        """PW5Mg2lXZ7lYjefzFXVYIAzDMyt2BZ+GjvZ7v/aJY4XsJAnFOHZIlkz3lo0ThFers32bUrNFwRF1F6DAI1dsGy13qPu8ASiqoQCwNYomGnH5AReQoVeIg6iAkWyZkcj2RTtDh5tCjjqZtlGHCododk""" +
        """Dji93UNpjBA2PhxXvBIkJJqndQUgsVUeooD+dKKuHKLtwBr53gUOhRmZRbRBqxD5NWTofrc05QWwtZtTEMJ7miui18fa5iZP+Ulq6rc8sUYAG4SkiDXocxrzD7Pz94XbFGHa3HnCXRpmrqm6g0N1sJ""" +
        """Ap4BKgpXW6RBAQ1lONYHRoyRKdnLuafFwYD7zP8SOIulzbbZLYx3M/PbSbwjdUWSICrwlb3SzoHWJKvUBLK8A4kDhpPqKtW3ZpyUfUaBGg8ZVprZe6GDrs7XbxJ0EAjZc/mgjObqzU6UPUC1tGrwnE""" +
        """fXV6PLtE9gLT2muxibUcHrF2xcHpUiG7PplzpIZpRlPR0UekRjK7PBapFQLhlHrVCTiolAstkgF+aok358nAOMoXuVp8yYlYOjB87lAWl6YOUzMua8FhCKEjArUaZ0Td2AIpsjG3zQveDZcvHErVzw""" +
        """OpmWMOCjnPV8imCQjc0rM4ODJMewKZA2Dpk1BVKwiAaGUNy3AChwzZ/6AUlaN+IhLs/Ikj2lsU63ok7awlIGyzvLFRMM0FGBmS9bN452ZSECnhmjqYjhDGGTHaxYLoRzM1OpO6NkckOSK2xGoxyKLL""" +
        """1gBccynigThkLQnkc0JfpDv645jlOAuwBdxJxTqcAgyAqFEjg4MTv7lTBbrWEyKe3RzgwVjTqyT8nIuEMEvLO4yutHSrDJtARXS+OCJ/sXmOO8goYhtA3zUU/WKwW5PKT8l4bjpUsIWD+cXs07jLvq""" +
        """vibUhlgFUTRkQmv0Tgmsd/DgtBGEhswhG0/kvXz5HkTZaABxJ/CUB0pmaZOMItcxMlazm55LtqlAbR/yx2JCKCEcgLgYvlvYIEOkM93hcgW2E5TAPE2iSFlTy98nSl+VOl/0VccgPkFaT6z6NcG7hD""" +
        """AIs+PqR8fryOQFNh2RkENjmOQkPKoSTX2YH1l8d5pg6S76kXMW7eYlwFZr1EkVgMcFEm1BEK7c8p4sEe594DZOs/DPpvaozzYAAAAAa0nSAAAAAABrXEcAAAANVAAAABtnaHZpc3VhbGl6ZS1lZDI1""" +
        """NTE5LW1sZHNhNjUAAABA2Tdw+a2WsZYxqvJ+hm8lRXF3Zs3nufHhCOzDCGjNTmG0U/BfbwZLMfHoxHJ7kLOJFefQ4O05a/xmvx2aaIo7BgAADO1zhnIQvYyqWvyfUKV7hzgd8WOzKEy3MhvtSmYSB9""" +
        """xgYH9hYWiGNsJh9tTfsVOF28sS+O+03D+Cv94Bb4Xb51CD8Y6MMcejbNFWMXe4ODTPs9om1x+QgrUEnvGu0VrIg4pgmjKeuRlfqdu1yw6YycOXgqTQBc6Z3HQfuHF1iZdYlXilGkXmnMYPeonE/igA""" +
        """V4rLne+a8zFVJYmkLkU6OmjfjtMVvsrfqOMYwZtCVZlirPo4yWCBsO/PvOmE7WIR0QBLnVN+8nHE070riX3cmlsMtgHa8vq6+1ZlHEgs8jUYTu+xxpQja4QtTY0dbeUR5nuh7F9amgh77Yvej4LOCe""" +
        """9QgzMejdNfErZqYwabAAhYqyydau00II4Xyo9rIkgWrSG4RqT6zBKUYyohsbYoWcor0njgheC/W7xRVeUSSxvhrgW30/6ngBsbefgiMElkqIjZ/4TQDK1dGQ2C0t81zhGZ+58c0oVx1LwhszAU0TxT""" +
        """fm/TJp5Zuy18vtmblhWSnj3jh8c4GyNBZHHNMvNBiQ9v7ukOEFhYTDJX8hYO2BHVsUTfhXumy9Y4nespy3Fr1LTjvZWVPaERQEKeaiwXlj38jYn/AauJRG8cqMkm1ewVFuKmJ4Xl5Gx/TWIZwA69jt""" +
        """P/V5Xq2L620Qplb1B77/uSwk5ldcSZI2Q0ot2Ygb+5CzHZMtxwnK7K+3RbleokJZ7mSJkUot8LlJBEICBxXOvWqj+OyLpUsOFyM8bz5brEKwL3xDoCPl2tsnCJAiXrk9Fb91Od8L+egkoOTQxd9+7n""" +
        """f4eO58XJ2YNF0aq87H9SYzDdc5ABgZBFNKvdkBlE/kxYpW6CE+7kNSbsdP05dvtiHncQdpmn6LCyKcBXjQqGv59rf3/x1E3OQz8fMl77iqY1Eju7vOU/aHb09PZbXvdyjdlBIe0Qqey5dJsLCb/ATL""" +
        """pzP59J5jxrrQHS0YeMg9xVZu1YICdDZfWtAoK1FtYYhECttv4HEyUPrORTh7fq3CEtzPm8B6WLsHirWar2S5sQDq89lpqkE0h0MEUmrTNTe7X0ek+OeFlsG24lba4ZdRlB0Uq8Z+P3h4g+f59gMtDO""" +
        """ULhRBIi2sfwuyCRYCPsmEE/LJOL+1trteuZjXtcACIwKfTNsRBdlX9zVkRezXnoOyeIYwztkNK6Vjm2ZDXQGgf3eW0UXoQW+accb4aFbyTJ+rr8B5jzMYCDPkiXtjr15sJLmgeDaI4OwrOlLpa4haD""" +
        """C6xINZ/GYGbc9Z7bjhhcrPGftUZAmYHdetUTnJ6Qq83lP6nUWg4a3PWtW+0z371dWzgFujloqzaGVKppqNS1ZYeHeMQJXuBYp2Af+3XW+jjgyGlbRVvQXxSX/sk+oF3HG0Gz/3EiT284IyAVi+c09w""" +
        """2eSZRYna1il9QZFvZ4PuvQ1FQRhY2My4VZcGJJwwtPHTeAIFnBRB0uEOaZmQtKp+EedHInF1g2RRyJtBnnC40FGAkdNipYB+hi3dB3JVvqZhp1AyzBoX1Nq+p6wFXUlDNg6J1jIDl/8lQn9hunWjpH""" +
        """Nf3Lte9eoFctBgF+SGLWa0V2C+BhTSmDNpL7OeNf9xImzrUmYkpokx7HWXIdvabgvy12B5tnbj0PkfY+g7uSdGCvUw3ew+roQPrx6gS1mUFMv8E611T5lGfsqAR34lHkyFvWmxkr/nM+dkGciDplRD""" +
        """2Xho4Pwq53fkOq9qJ7F4EtV9UoR7NspGz7+alD6wsf+koMqGowsHEILJvFjJ5NmhdgSEiEcZ1hPv8asjr2FNZdFZ7HTSL9EhBUOHFhbk5wyPeTqqeAeAcyEZ20EO7Gr0lBRe4bi911ruvkCC/NhHK+""" +
        """HEMrX5XmX8FsPaKvkeapWgxChdG77kma0M5WPVOOVPJyigyjLToSWOuFI1v4sjTTzf01nW1e7JVSLs3NILGZt9sJgy22Bn5FYuA8Fk5duh1fxnMUJKWeb8YGMHFuJ0wTeJh5Nh3xO+5RwjzDdcutth""" +
        """atYelmcwjHUDkexkCxenUyCBi85Pugm3Rj8ZAXyIf9Z164RHFV1Q9XpKf4i0Yfxbe6uCVsFo42cuhA9CzpaedtK3A+AoKfUbd8xWU632tUhfFCeav6OgdRKcCJdHXZeQRftMLSM+l2sCoYxwzqlK8a""" +
        """N0D4hiMyyin306U1FadH9GSawyXSV7qRrV8VTvwWoRcUXkEP8cJAI+GB+lr9CJhK96HmXa6fYTAtxRJnRw+5CNGT4WxK/LeSb76naXb6rJ/pdfkC35JWL9p/ZOZX3PCyigiCxN1IPkcpoWv4UAWKJD""" +
        """i6Wqt3m4Zq3fqe/E+ifhCCcxms8hSQEM9cZ0ecJnX8pzyDsjL9b/zD5zSHE/SfkGqY6Ge2W+hH/BbWj5Q0NlgNcLlMklbt9JFQzbvvjVqkpyZ9I0a21sNJpXGQVSo1O+PDcGFQHtHIkLDvbrxH2XgX""" +
        """Zz+AqJtA21UMMJJ3KCLYDb6DQcuHHE8w1VVYw7zyQ3fsl6zQ+/Ppo1LACeKJ5D71WINeYiHhWYYSm1697poQqq0pDPt4EBhGxppnhZ1JnMY7pPTafuksyrUFPxG/rfgTCXr9eCz3xHh4XC6iwaim4y""" +
        """ns273nq4AVjHV3qQDOLf9SHXYfPPsg06f1dnAZ1udjNfNcuQCVV5CB3leDjI4crZ757m8SZXCjHMaeIARUap1dqP3RCLs+dsROvmNnezwyGB9gHIK5AhGfBzlg/5KUAXqLsrwk4UIUho3hv6BILXnF""" +
        """Xl4AEaqbY7/e/GsCPi6N6zt+cUPYSERvAT6zE2ekhahSS4O4cwtFBouF2XITC8h1u5WBW2pVtDvCpAxblZPnClYXA3o7jbgDNeGRoSyxdramn4dot6HfyOMwQjPw4mwLKlj54SUwQoGsfGYhVIexXw""" +
        """lhHO2D7irkbENZJSDwhQq+BvAPl3/WIiV32OFdnLvOzA16zFWU+KwNH5fINDZoNQ5QZzg47f2Gm1yA0SKPu/tuCxI1IjgM4cj1i6fSfYzcXZIXcnYZBvaDvP+eEEQYvnOW6/awlU1TWPA8ZWqSQiqW""" +
        """GnEu4TvxxW6t9UQTnh6VMACJ85jHVH4TkbEFwaW23aNBSdhidmm4w5l6G7KFCAsRma31twREt+/rJYgzycjdKzF9SO1HNAZ5Z8V2OyNhJ/V/x/sPqmFLe/MccYWX4R0yH9h7wguXV6bvOaw5es+AUs""" +
        """9P0YdV7uUNLiil1MUR+0z8uCKeJNh+NVUarXXewXKVR7dVY4Jmz1vnZPWB5xhAORQ0T/aLtKHhOkTaeBUPKLfwab+KieKqOut0wITVV1H5PvhnIs6HfgFSiPIrDKcpZMz55Z+GK044xIVq1fg1meLF""" +
        """nOW2LScCO2a+Htfx2kydOJuoAKro6/NuXKL9oXwiMv9pejDcn5yiWgKBRg8C7B6j3x0NobGKcNWN+0pb0hyY9bQzQyZj/vV3WsXmFwVKxWGCOwr8lzA9XMSeas4lOrtBNpU+ijdUDMUdcKpoKv7aY8""" +
        """GZ8ZWCx+1W+Qgyt9+ZeVmPuUlwEqCeLDBrwmbhRrY8ze6VIIOOD4w8cY+/76q/jCO+wZCjnjJFZmSS8YYlLw5sgU4I8NLp2mApVufnVyYeSSbWBv7DY+khP94Y6dCxpdrYpQXY+bnlm50Tb14xZ+Dm""" +
        """xy+GC9dJXokypPKdPRXcRYVSZC+m2D1t7GcIX1u+W/7JXskhrk6scUP/vgpogJc8DGxEcYSUkMbR8k4jwvbIVDc61l82Cq0pawhfg6GYuwzcsEA2VEwggkGcWHXXLvnh4iywFYVKt6IHs/qn3VkUeL""" +
        """akbmM0/X6CeDIjmnmFSzBkZhDZSp12d7+LH7/sG7pEPNVv0P+E46lBi6uprboHGO9KwnmN5ojaSzuwbL+1rD7TVkAM2+sRwKyRk5MHheKRf/dQ7aiqTR2YVXfSOc4SNnt/C+Ai0tV6hWBjO31Kl8g5""" +
        """bxcV/LL7CITubyxng7cS6jR6MWSBM07OoDNy+7EIDl/mEDN7RMvAC99ZEXm6S0mMtx2AMsKdtzEzwx1KCb4dFlcNazGR6R3+yTluj/PEGjgIDQqNJID29sgMWylQULmCw+dJPqN+lpwvLlEcwlqR07""" +
        """21UoaO21839lwimMEyy8KLQuaRv8KvJDML3afTQEVJJcUu2CmqpX/40Yj3R5pw+cMQVpmMMzWHTw3lAQaHK/fLGOYhN+RQ7NhJIfSbArNgw+Pqix/P2eikuQaL3EM+9OFPFXjlCcjyqpLf1042nLbD""" +
        """eswAG7j2VhMUYNnqxnsjvCU+UkDW+3+9EU6CV+6lexrA0l4cY6NokLYKxZHfcqohXckkC3M5eXxuYaeSwE4SxkKhkEkg8mLEShc6ERFRuMkcbK4/RLbJbdFCpE0O4jge4AAAAAAAAAAAAAAAAAAAAA""" +
        """AAAAAAAAAAAAAAAFBxAUGRw="}],"publishedKeyId":null,"bucket":{"endpoint":"https://s3.eu-north-1.amazonaws.com","region":"eu-north-1","bucket":"my-bucket""" +
        """","pathStyle":false},"credentials":{"accessKey":"AKIDPHONE","secretKey":"phone-secret"},"pairing":null,"seen":{"ids":{}},"items":[],"draftOps":[],"dra""" +
        """ftsOfferSeen":null}"""
